const express = require('express');
const { sendSuccess, sendError, sendValidationError } = require('../utils/response');
const { findOwnedCycle } = require('../utils/ownership');
const { enforcePremiumFeature } = require('../utils/subscription');
const { parseAquacultureMessage } = require('../utils/chatbotParser');

function getUserPondsAndCycles(db, userId) {
  const ponds = db
    .prepare(
      `SELECT p.id, p.code, p.name, p.pond_type, p.status, p.location_id, l.name AS location_name
       FROM ponds p
       JOIN locations l ON l.id = p.location_id
       WHERE l.user_id = ?
       ORDER BY p.id ASC`
    )
    .all(Number(userId));

  const cycles = db
    .prepare(
      `SELECT c.id, c.pond_id, c.cycle_code, c.name, c.status, c.start_date
       FROM cycles c
       JOIN ponds p ON p.id = c.pond_id
       JOIN locations l ON l.id = p.location_id
       WHERE l.user_id = ?
       ORDER BY c.id DESC`
    )
    .all(Number(userId));

  return { ponds, cycles };
}

function persistConfirmedDraft(db, userId, draft) {
  const payload = JSON.parse(draft.payload_json);
  const ownedCycle = findOwnedCycle(db, payload.cycle_id, userId);
  if (!ownedCycle) {
    throw new Error('Siklus tujuan tidak ditemukan atau bukan milik Anda');
  }

  let createdId = null;
  let moduleLabel = 'Pencatatan';

  db.exec('BEGIN;');
  try {
    switch (payload.record_type) {
      case 'cost': {
        const res = db
          .prepare(
            `INSERT INTO production_costs (cycle_id, cost_date, category, item_name, quantity, unit, unit_price, total_amount, notes)
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`
          )
          .run(
            ownedCycle.id,
            payload.cost_date,
            payload.category,
            payload.item_name,
            payload.quantity,
            payload.unit,
            payload.unit_price,
            payload.total_amount,
            payload.notes || null
          );
        createdId = Number(res.lastInsertRowid);
        moduleLabel = 'Biaya Produksi';
        break;
      }
      case 'feeding': {
        const res = db
          .prepare(
            `INSERT INTO feedings (cycle_id, feed_date, feed_time, feed_type, feed_kg, feed_cost, notes)
             VALUES (?, ?, ?, ?, ?, ?, ?)`
          )
          .run(
            ownedCycle.id,
            payload.feed_date,
            payload.feed_time,
            payload.feed_type,
            payload.feed_kg,
            payload.feed_cost || 0,
            payload.notes || null
          );
        createdId = Number(res.lastInsertRowid);
        moduleLabel = 'Pemberian Pakan';
        break;
      }
      case 'sampling': {
        const res = db
          .prepare(
            `INSERT INTO samplings (cycle_id, sampling_date, sample_count, avg_weight_gram, avg_length_cm, notes)
             VALUES (?, ?, ?, ?, ?, ?)`
          )
          .run(
            ownedCycle.id,
            payload.sampling_date,
            payload.sample_count,
            payload.avg_weight_gram,
            payload.avg_length_cm || 0,
            payload.notes || null
          );
        createdId = Number(res.lastInsertRowid);
        moduleLabel = 'Sampling Pertumbuhan';
        break;
      }
      case 'mortality': {
        const res = db
          .prepare(
            `INSERT INTO mortalities (cycle_id, mortality_date, dead_count, cause, notes)
             VALUES (?, ?, ?, ?, ?)`
          )
          .run(
            ownedCycle.id,
            payload.mortality_date,
            payload.dead_count,
            payload.cause || null,
            payload.notes || null
          );
        createdId = Number(res.lastInsertRowid);
        moduleLabel = 'Kematian Ikan';
        break;
      }
      case 'harvest': {
        const res = db
          .prepare(
            `INSERT INTO harvests (cycle_id, harvest_date, fish_count, total_weight_kg, price_per_kg, total_revenue, notes)
             VALUES (?, ?, ?, ?, ?, ?, ?)`
          )
          .run(
            ownedCycle.id,
            payload.harvest_date,
            payload.fish_count || 0,
            payload.total_weight_kg,
            payload.price_per_kg,
            payload.total_revenue,
            payload.notes || null
          );
        createdId = Number(res.lastInsertRowid);
        moduleLabel = 'Hasil Panen';
        break;
      }
      case 'sale': {
        const res = db
          .prepare(
            `INSERT INTO sales (cycle_id, sale_date, buyer_name, fish_count, weight_kg, price_per_kg, total_payment, notes)
             VALUES (?, ?, ?, ?, ?, ?, ?, ?)`
          )
          .run(
            ownedCycle.id,
            payload.sale_date,
            payload.buyer_name,
            payload.fish_count || 0,
            payload.weight_kg,
            payload.price_per_kg,
            payload.total_payment,
            payload.notes || null
          );
        createdId = Number(res.lastInsertRowid);
        moduleLabel = 'Penjualan';
        break;
      }
      default:
        throw new Error('Jenis pencatatan chatbot tidak didukung');
    }

    db.prepare(
      `UPDATE chatbot_drafts
       SET status = 'confirmed', created_record_id = ?, updated_at = CURRENT_TIMESTAMP
       WHERE id = ?`
    ).run(createdId, draft.id);

    const successMessage = `Berhasil! ${moduleLabel} telah disimpan ke ${ownedCycle.pond_name} (${ownedCycle.cycle_code}).`;
    db.prepare(
      `INSERT INTO chatbot_messages (user_id, draft_id, source, sender, message_text)
       VALUES (?, ?, ?, 'bot', ?)`
    ).run(userId, draft.id, draft.source, successMessage);

    db.exec('COMMIT;');
    return {
      created_record_id: createdId,
      record_type: payload.record_type,
      cycle_id: ownedCycle.id,
      bot_message: successMessage,
    };
  } catch (err) {
    db.exec('ROLLBACK;');
    throw err;
  }
}

function formatDraftDto(row) {
  if (!row) return null;
  return {
    id: row.id,
    source: row.source,
    raw_message: row.raw_message,
    record_type: row.record_type,
    status: row.status,
    payload: JSON.parse(row.payload_json || '{}'),
    missing_fields: JSON.parse(row.missing_fields_json || '[]'),
    summary_text: row.summary_text,
    created_record_id: row.created_record_id,
    created_at: row.created_at,
  };
}

function processChatbotInput(db, userId, rawMessage, source = 'app', explicitDraftId = null) {
  const messageText = String(rawMessage || '').trim();
  const lower = messageText.toLowerCase();

  let activeDraft = null;
  if (explicitDraftId) {
    activeDraft = db
      .prepare("SELECT * FROM chatbot_drafts WHERE id = ? AND user_id = ? AND status IN ('needs_clarification', 'awaiting_confirmation')")
      .get(Number(explicitDraftId), Number(userId));
  } else {
    activeDraft = db
      .prepare("SELECT * FROM chatbot_drafts WHERE user_id = ? AND status IN ('needs_clarification', 'awaiting_confirmation') ORDER BY id DESC LIMIT 1")
      .get(Number(userId));
  }

  // Handle textual confirmation/cancellation on an awaiting draft
  if (activeDraft && activeDraft.status === 'awaiting_confirmation') {
    if (/^(ya|iya|ok|oke|konfirmasi|simpan|setuju|betul|benar)$/i.test(lower)) {
      db.prepare(
        `INSERT INTO chatbot_messages (user_id, draft_id, source, sender, message_text)
         VALUES (?, ?, ?, 'user', ?)`
      ).run(userId, activeDraft.id, source, messageText);

      const saved = persistConfirmedDraft(db, userId, activeDraft);
      const updatedDraft = db.prepare('SELECT * FROM chatbot_drafts WHERE id = ?').get(activeDraft.id);
      return {
        bot_message: saved.bot_message,
        draft: formatDraftDto(updatedDraft),
        saved_record: saved,
      };
    }
    if (/^(batal|cancel|tidak|gak jadi|hapus)$/i.test(lower)) {
      db.prepare(
        `UPDATE chatbot_drafts SET status = 'cancelled', updated_at = CURRENT_TIMESTAMP WHERE id = ?`
      ).run(activeDraft.id);
      db.prepare(
        `INSERT INTO chatbot_messages (user_id, draft_id, source, sender, message_text)
         VALUES (?, ?, ?, 'user', ?)`
      ).run(userId, activeDraft.id, source, messageText);
      const cancelMsg = 'Pencatatan dibatalkan. Silakan kirim pesan baru kapan saja.';
      db.prepare(
        `INSERT INTO chatbot_messages (user_id, draft_id, source, sender, message_text)
         VALUES (?, ?, ?, 'bot', ?)`
      ).run(userId, activeDraft.id, source, cancelMsg);
      return {
        bot_message: cancelMsg,
        draft: formatDraftDto(db.prepare('SELECT * FROM chatbot_drafts WHERE id = ?').get(activeDraft.id)),
        saved_record: null,
      };
    }
  }

  const { ponds, cycles } = getUserPondsAndCycles(db, userId);
  const existingPayload =
    activeDraft && activeDraft.status === 'needs_clarification'
      ? JSON.parse(activeDraft.payload_json || '{}')
      : null;

  const parsed = parseAquacultureMessage(messageText, ponds, cycles, existingPayload);

  let draftId;
  if (activeDraft && activeDraft.status === 'needs_clarification') {
    draftId = activeDraft.id;
    db.prepare(
      `UPDATE chatbot_drafts
       SET raw_message = ?, record_type = ?, status = ?, payload_json = ?, missing_fields_json = ?, summary_text = ?, updated_at = CURRENT_TIMESTAMP
       WHERE id = ?`
    ).run(
      parsed.payload.raw_combined || messageText,
      parsed.payload.record_type || null,
      parsed.status,
      JSON.stringify(parsed.payload),
      JSON.stringify(parsed.missing_fields),
      parsed.summary_text || '',
      draftId
    );
  } else {
    // Cancel stale awaiting draft if user sends a brand new record request
    if (activeDraft) {
      db.prepare(
        `UPDATE chatbot_drafts SET status = 'cancelled', updated_at = CURRENT_TIMESTAMP WHERE id = ?`
      ).run(activeDraft.id);
    }
    const res = db
      .prepare(
        `INSERT INTO chatbot_drafts (user_id, source, raw_message, record_type, status, payload_json, missing_fields_json, summary_text)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?)`
      )
      .run(
        userId,
        source,
        messageText,
        parsed.payload.record_type || null,
        parsed.status,
        JSON.stringify(parsed.payload),
        JSON.stringify(parsed.missing_fields),
        parsed.summary_text || ''
      );
    draftId = Number(res.lastInsertRowid);
  }

  db.prepare(
    `INSERT INTO chatbot_messages (user_id, draft_id, source, sender, message_text)
     VALUES (?, ?, ?, 'user', ?)`
  ).run(userId, draftId, source, messageText);

  db.prepare(
    `INSERT INTO chatbot_messages (user_id, draft_id, source, sender, message_text)
     VALUES (?, ?, ?, 'bot', ?)`
  ).run(userId, draftId, source, parsed.reply);

  const savedDraft = db.prepare('SELECT * FROM chatbot_drafts WHERE id = ?').get(draftId);
  return {
    bot_message: parsed.reply,
    draft: formatDraftDto(savedDraft),
    saved_record: null,
  };
}

function getRecentChatMessages(db, userId) {
  return db
    .prepare(
      `SELECT id, draft_id, source, sender, message_text, created_at
       FROM chatbot_messages
       WHERE user_id = ?
       ORDER BY id ASC
       LIMIT 100`
    )
    .all(Number(userId));
}

function createChatbotRouter(db) {
  const router = express.Router();

  router.get('/messages', (req, res) => {
    const messages = getRecentChatMessages(db, req.user.id);
    const activeDraft = db
      .prepare("SELECT * FROM chatbot_drafts WHERE user_id = ? AND status IN ('needs_clarification', 'awaiting_confirmation') ORDER BY id DESC LIMIT 1")
      .get(req.user.id);

    return sendSuccess(res, 'Riwayat percakapan chatbot dimuat', {
      messages,
      active_draft: formatDraftDto(activeDraft),
    });
  });

  router.post('/message', (req, res) => {
    const check = enforcePremiumFeature(
      db,
      res,
      req.user.id,
      'can_use_chatbot',
      'Fitur Chatbot pencatatan otomatis memerlukan Paket Premium (masa uji coba 2 bulan telah berakhir).'
    );
    if (!check.allowed) return;

    const message = String(req.body?.message || '').trim();
    if (!message) {
      return sendValidationError(res, { message: ['Pesan tidak boleh kosong'] });
    }

    const result = processChatbotInput(db, req.user.id, message, 'app', req.body?.draft_id || null);
    return sendSuccess(res, 'Pesan chatbot diproses', {
      ...result,
      messages: getRecentChatMessages(db, req.user.id),
    });
  });

  router.post('/confirm/:draftId', (req, res) => {
    const check = enforcePremiumFeature(
      db,
      res,
      req.user.id,
      'can_use_chatbot',
      'Fitur Chatbot pencatatan otomatis memerlukan Paket Premium.'
    );
    if (!check.allowed) return;

    const draft = db
      .prepare('SELECT * FROM chatbot_drafts WHERE id = ? AND user_id = ?')
      .get(Number(req.params.draftId), req.user.id);

    if (!draft) return sendError(res, 'Draft pencatatan tidak ditemukan', 404);
    if (draft.status === 'confirmed') {
      return sendError(res, 'Draft ini sudah disimpan sebelumnya', 400);
    }
    if (draft.status !== 'awaiting_confirmation') {
      return sendError(res, 'Informasi pencatatan belum lengkap untuk dikonfirmasi', 400);
    }

    const saved = persistConfirmedDraft(db, req.user.id, draft);
    const updatedDraft = db.prepare('SELECT * FROM chatbot_drafts WHERE id = ?').get(draft.id);

    return sendSuccess(res, saved.bot_message, {
      bot_message: saved.bot_message,
      draft: formatDraftDto(updatedDraft),
      saved_record: saved,
      messages: getRecentChatMessages(db, req.user.id),
    });
  });

  router.post('/cancel/:draftId', (req, res) => {
    const draft = db
      .prepare('SELECT * FROM chatbot_drafts WHERE id = ? AND user_id = ?')
      .get(Number(req.params.draftId), req.user.id);
    if (!draft) return sendError(res, 'Draft pencatatan tidak ditemukan', 404);

    db.prepare(
      `UPDATE chatbot_drafts SET status = 'cancelled', updated_at = CURRENT_TIMESTAMP WHERE id = ?`
    ).run(draft.id);
    db.prepare(
      `INSERT INTO chatbot_messages (user_id, draft_id, source, sender, message_text)
       VALUES (?, ?, 'app', 'bot', 'Pencatatan dibatalkan.')`
    ).run(req.user.id, draft.id);

    return sendSuccess(res, 'Draft pencatatan dibatalkan', {
      draft: formatDraftDto(db.prepare('SELECT * FROM chatbot_drafts WHERE id = ?').get(draft.id)),
      messages: getRecentChatMessages(db, req.user.id),
    });
  });

  return router;
}

module.exports = {
  createChatbotRouter,
  processChatbotInput,
};
