function todayIso() {
  return new Date().toISOString().slice(0, 10);
}

function yesterdayIso() {
  return new Date(Date.now() - 24 * 60 * 60 * 1000).toISOString().slice(0, 10);
}

function formatRupiahId(val) {
  return `Rp ${Math.round(Number(val) || 0).toLocaleString('id-ID')}`;
}

function parseDateFromText(text) {
  const lower = text.toLowerCase();
  if (lower.includes('kemarin')) return yesterdayIso();
  if (lower.includes('hari ini') || lower.includes('tadi')) return todayIso();

  const isoMatch = text.match(/\b(20\d{2})-(\d{2})-(\d{2})\b/);
  if (isoMatch) return isoMatch[0];

  const dmyMatch = text.match(/\b(\d{1,2})[\/\-](\d{1,2})[\/\-](20\d{2})\b/);
  if (dmyMatch) {
    const day = dmyMatch[1].padStart(2, '0');
    const month = dmyMatch[2].padStart(2, '0');
    return `${dmyMatch[3]}-${month}-${day}`;
  }
  return todayIso();
}

function parseTimeFromText(text) {
  const lower = text.toLowerCase();
  const hhmm = text.match(/\b([01]?\d|2[0-3])[:.]([0-5]\d)\b/);
  if (hhmm) return `${hhmm[1].padStart(2, '0')}:${hhmm[2]}`;
  if (lower.includes('pagi')) return '07:30';
  if (lower.includes('siang')) return '12:00';
  if (lower.includes('sore')) return '16:30';
  if (lower.includes('malam')) return '19:00';
  return new Date().toTimeString().slice(0, 5);
}

function parseCurrencyValues(text) {
  // Normalize stray space inside thousand separators like "80. 000" -> "80.000"
  const normalizedText = text.replace(/(\d)([.,])\s+(\d{3})\b/g, '$1$2$3');
  // Detects Rp100.000, Rp 100rb, 100k, 1.5jt, 28.000/kg, etc.
  const results = [];
  const regex = /(?:rp\.?\s*)?(\d+(?:[.,]\d{3})+|\d+(?:[.,]\d+)?)(?:\s*(jt|juta|rb|ribu|k)\b)?(\s*\/\s*kg)?/gi;
  let match;
  while ((match = regex.exec(normalizedText)) !== null) {
    const full = match[0];
    const hasRp = /^rp/i.test(full.trim());
    const suffix = (match[2] || '').toLowerCase();
    const perKg = Boolean(match[3]);

    // Skip numbers immediately followed by non-currency units (e.g. "10 kg", "30 ekor") unless "Rp" prefix
    const afterMatch = normalizedText.slice(match.index + full.length);
    if (!hasRp && !suffix && !perKg && /^\s*(kg|kilogram|gram|gr|g|cm|ekor|liter|ltr|l|sak|karung|paket|botol)\b/i.test(afterMatch)) {
      continue;
    }

    let numStr = match[1];
    if (/^\d{1,3}(\.\d{3})+$/.test(numStr)) {
      numStr = numStr.replace(/\./g, '');
    } else if (/^\d{1,3}(,\d{3})+$/.test(numStr)) {
      numStr = numStr.replace(/,/g, '');
    } else {
      numStr = numStr.replace(',', '.');
    }

    let val = Number(numStr);
    if (!Number.isFinite(val) || val <= 0) continue;

    if (suffix === 'jt' || suffix === 'juta') {
      val *= 1_000_000;
    } else if (suffix === 'rb' || suffix === 'ribu' || suffix === 'k') {
      val *= 1_000;
    }

    if (hasRp || suffix || perKg || val >= 1000) {
      results.push({ value: Math.round(val), perKg, raw: full.trim() });
    }
  }
  return results;
}

function parseQuantityAndUnit(text) {
  const unitRegex = /(\d+(?:[.,]\d+)?)\s*(kg|kilogram|gram|gr|g|cm|ekor|liter|ltr|l|sak|karung|paket|botol|pcs|unit)\b/gi;
  const matches = [];
  let m;
  while ((m = unitRegex.exec(text)) !== null) {
    const qty = Number(m[1].replace(',', '.'));
    let unit = m[2].toLowerCase();
    if (unit === 'kilogram') unit = 'kg';
    if (unit === 'gr' || unit === 'g') unit = 'gram';
    if (unit === 'ltr' || unit === 'l') unit = 'liter';
    if (Number.isFinite(qty) && qty > 0) {
      matches.push({ value: qty, unit, raw: m[0] });
    }
  }
  return matches;
}

function matchPondFromText(text, ponds) {
  if (!ponds || ponds.length === 0) return { pond: null, ambiguous: false, candidates: [] };
  const lower = text.toLowerCase();

  // Direct code or full name match first
  const exactMatches = ponds.filter((p) => {
    const code = (p.code || '').toLowerCase();
    const name = (p.name || '').toLowerCase();
    return (code && lower.includes(code)) || (name && lower.includes(name));
  });
  if (exactMatches.length === 1) return { pond: exactMatches[0], ambiguous: false, candidates: exactMatches };
  if (exactMatches.length > 1) return { pond: null, ambiguous: true, candidates: exactMatches };

  // Extract token after "kolam <token>" (prefer trailing identifier if user wrote e.g. "kolam terpal a1")
  const kolamMatch = lower.match(/\bkolam\s+([a-z0-9\-\s]+?)(?=,|\.|$)/i);
  if (kolamMatch) {
    const phrase = kolamMatch[1].trim().toLowerCase();
    const tokens = phrase.split(/\s+/).filter((t) => t && t !== 'kolam');
    const token = tokens[tokens.length - 1] || phrase;

    const tokenMatches = ponds.filter((p) => {
      const nameWords = (p.name || '').toLowerCase().split(/[\s\-_]+/).filter((w) => w && w !== 'kolam');
      const codeWords = (p.code || '').toLowerCase().split(/[\s\-_]+/).filter(Boolean);
      const allWords = [...nameWords, ...codeWords];
      return (
        allWords.some((w) => w === token || w.startsWith(token)) ||
        (token.length >= 3 && ((p.name || '').toLowerCase().includes(phrase) || (p.code || '').toLowerCase().includes(token)))
      );
    });
    if (tokenMatches.length === 1) return { pond: tokenMatches[0], ambiguous: false, candidates: tokenMatches };
    if (tokenMatches.length > 1) return { pond: null, ambiguous: true, candidates: tokenMatches };
  }

  return { pond: null, ambiguous: false, candidates: ponds };
}

function findTargetCycleForPond(pondId, cycles) {
  if (!pondId) return null;
  const pondCycles = cycles.filter((c) => Number(c.pond_id) === Number(pondId));
  return (
    pondCycles.find((c) => c.status === 'active') ||
    pondCycles.find((c) => c.status === 'preparation') ||
    pondCycles[0] ||
    null
  );
}

function detectIntent(text, currencies) {
  const lower = text.toLowerCase();
  const hasMoney = currencies.length > 0;

  if (/\b(mati|kematian|mortalitas)\b/.test(lower)) return 'mortality';
  if (/\b(sampling|sampel|ukur|bobot|panjang)\b/.test(lower)) return 'sampling';
  if (/\b(jual|penjualan|terjual|pembeli)\b/.test(lower)) return 'sale';
  if (/\b(panen|dipanen)\b/.test(lower)) return 'harvest';
  if (/\b(benih|bibit)\b/.test(lower)) return 'cost_seed';
  if (/\b(obat|vitamin|probiotik|em4|garam)\b/.test(lower)) return 'cost_medicine';
  if (/\b(pendukung|aerator|jaring|listrik|operasional|beli|bayar|biaya|pengeluaran)\b/.test(lower)) {
    return /\bpakan|pelet\b/.test(lower) ? 'cost_feed' : /\b(aerator|jaring|pendukung|terpal)\b/.test(lower) ? 'cost_support' : 'cost_other';
  }
  if (/\b(beri pakan|kasih pakan|pemberian pakan|tebar pakan|pakan pagi|pakan sore|pelet)\b/.test(lower)) {
    return hasMoney && /\bbeli\b/.test(lower) ? 'cost_feed' : 'feeding';
  }
  if (/\bpakan\b/.test(lower)) {
    return hasMoney ? 'cost_feed' : 'feeding';
  }
  return null;
}

function extractPondSummaryLine(payload) {
  const pondLabel = payload.pond_name ? `${payload.pond_name} (${payload.cycle_code || 'Siklus Aktif'})` : '-';
  switch (payload.record_type) {
    case 'cost':
      return [
        `Jenis: Biaya Produksi (${payload.category_label || payload.category})`,
        `Barang: ${payload.item_name}`,
        `Jumlah: ${payload.quantity} ${payload.unit} × ${formatRupiahId(payload.unit_price)}`,
        `Total Biaya: ${formatRupiahId(payload.total_amount)}`,
        `Tanggal: ${payload.cost_date}`,
        `Kolam/Siklus: ${pondLabel}`,
      ].join('\n');
    case 'feeding':
      return [
        `Jenis: Pemberian Pakan Harian`,
        `Pakan: ${payload.feed_type}`,
        `Jumlah: ${payload.feed_kg} kg`,
        payload.feed_cost > 0 ? `Estimasi Biaya: ${formatRupiahId(payload.feed_cost)}` : null,
        `Waktu: ${payload.feed_date} ${payload.feed_time}`,
        `Kolam/Siklus: ${pondLabel}`,
      ]
        .filter(Boolean)
        .join('\n');
    case 'sampling':
      return [
        `Jenis: Sampling Pertumbuhan Ikan`,
        `Sampel: ${payload.sample_count} ekor`,
        `Berat Rata-rata: ${payload.avg_weight_gram} gram`,
        `Panjang Rata-rata: ${payload.avg_length_cm} cm`,
        `Tanggal: ${payload.sampling_date}`,
        `Kolam/Siklus: ${pondLabel}`,
      ].join('\n');
    case 'mortality':
      return [
        `Jenis: Pencatatan Kematian Ikan`,
        `Jumlah Mati: ${payload.dead_count} ekor`,
        `Penyebab: ${payload.cause || 'Tidak disebutkan'}`,
        `Tanggal: ${payload.mortality_date}`,
        `Kolam/Siklus: ${pondLabel}`,
      ].join('\n');
    case 'harvest':
      return [
        `Jenis: Pencatatan Hasil Panen`,
        `Berat Panen: ${payload.total_weight_kg} kg (${payload.fish_count} ekor)`,
        `Harga: ${formatRupiahId(payload.price_per_kg)}/kg`,
        `Total Nilai: ${formatRupiahId(payload.total_revenue)}`,
        `Tanggal: ${payload.harvest_date}`,
        `Kolam/Siklus: ${pondLabel}`,
      ].join('\n');
    case 'sale':
      return [
        `Jenis: Pencatatan Penjualan`,
        `Pembeli: ${payload.buyer_name}`,
        `Berat: ${payload.weight_kg} kg × ${formatRupiahId(payload.price_per_kg)}/kg`,
        `Total Pembayaran: ${formatRupiahId(payload.total_payment)}`,
        `Tanggal: ${payload.sale_date}`,
        `Kolam/Siklus: ${pondLabel}`,
      ].join('\n');
    default:
      return '';
  }
}

function categoryLabelId(cat) {
  switch (cat) {
    case 'seed':
      return 'Benih Nila';
    case 'feed':
      return 'Pakan';
    case 'medicine':
      return 'Obat & Vitamin';
    case 'support':
      return 'Bahan Pendukung';
    default:
      return 'Operasional Lainnya';
  }
}

function parseAquacultureMessage(rawText, ponds, cycles, existingDraftPayload = null) {
  const text = String(rawText || '').trim();
  const combinedText = existingDraftPayload?.raw_combined
    ? `${existingDraftPayload.raw_combined} ${text}`
    : text;

  const currencies = parseCurrencyValues(combinedText);
  const quantities = parseQuantityAndUnit(combinedText);
  const dateStr = parseDateFromText(combinedText);
  const timeStr = parseTimeFromText(combinedText);
  const pondMatch = matchPondFromText(combinedText, ponds);
  const intent = existingDraftPayload?.intent || detectIntent(combinedText, currencies);

  const missingFields = [];
  const warnings = [];

  if (!intent) {
    return {
      status: 'needs_clarification',
      missing_fields: ['intent'],
      payload: { raw_combined: combinedText },
      reply:
        'Maaf, saya belum mengenali jenis pencatatannya. Contoh format:\n' +
        '• "Pakan 10 kg, Rp100.000, kolam B"\n' +
        '• "Beri pakan 5 kg pelet 781 kolam A pagi"\n' +
        '• "Sampling 30 ekor berat 150 gr panjang 18 cm kolam A"\n' +
        '• "Ikan mati 5 ekor kolam B karena cuaca"',
      summary_text: '',
    };
  }

  let resolvedPond = pondMatch.pond;
  if (!resolvedPond && existingDraftPayload?.pond_id) {
    resolvedPond = ponds.find((p) => Number(p.id) === Number(existingDraftPayload.pond_id)) || null;
  }

  if (!resolvedPond) {
    missingFields.push('pond');
    if (pondMatch.ambiguous && pondMatch.candidates.length > 0) {
      warnings.push(
        `Nama kolam cocok dengan lebih dari satu kolam (${pondMatch.candidates.map((p) => p.name).join(', ')}).`
      );
    } else if (ponds.length > 0) {
      warnings.push(`Kolam belum disebut. Pilihan Anda: ${ponds.map((p) => `${p.name} (${p.code})`).join(', ')}.`);
    } else {
      warnings.push('Anda belum memiliki kolam. Buat kolam terlebih dahulu di menu Kolam.');
    }
  }

  const activeCycle = resolvedPond ? findTargetCycleForPond(resolvedPond.id, cycles) : null;
  if (resolvedPond && !activeCycle) {
    missingFields.push('cycle');
    warnings.push(`Kolam ${resolvedPond.name} belum memiliki siklus budidaya.`);
  }

  const payload = {
    raw_combined: combinedText,
    intent,
    pond_id: resolvedPond?.id || null,
    pond_name: resolvedPond?.name || null,
    pond_code: resolvedPond?.code || null,
    cycle_id: activeCycle?.id || null,
    cycle_code: activeCycle?.cycle_code || null,
  };

  if (intent.startsWith('cost_')) {
    const category = intent.replace('cost_', '');
    const mainQty = quantities[0] || { value: 1, unit: category === 'seed' ? 'ekor' : category === 'feed' ? 'kg' : 'unit' };
    const money = currencies[currencies.length - 1];
    if (!money) missingFields.push('amount');

    const totalAmount = money ? money.value : 0;
    const unitPrice = mainQty.value > 0 ? Number((totalAmount / mainQty.value).toFixed(2)) : totalAmount;
    const itemName =
      category === 'feed'
        ? 'Pembelian Pakan'
        : category === 'seed'
        ? 'Pembelian Benih Nila'
        : category === 'medicine'
        ? 'Pembelian Obat & Vitamin'
        : category === 'support'
        ? 'Pembelian Bahan Pendukung'
        : 'Pengeluaran Operasional';

    Object.assign(payload, {
      record_type: 'cost',
      category,
      category_label: categoryLabelId(category),
      item_name: itemName,
      cost_date: dateStr,
      quantity: mainQty.value,
      unit: mainQty.unit,
      unit_price: unitPrice,
      total_amount: totalAmount,
      notes: `Dicatat via Chatbot: "${text}"`,
    });
  } else if (intent === 'feeding') {
    const kgQty = quantities.find((q) => q.unit === 'kg') || quantities[0];
    if (!kgQty) missingFields.push('feed_kg');
    const feedCost = currencies.length > 0 ? currencies[0].value : 0;
    const feedTypeMatch = combinedText.match(/\b(pelet[\w\s\-]*?)(?=\s+\d|\s+kolam|\s+pagi|\s+sore|$)/i);

    Object.assign(payload, {
      record_type: 'feeding',
      feed_date: dateStr,
      feed_time: timeStr,
      feed_type: feedTypeMatch ? feedTypeMatch[1].trim() : 'Pelet Nila',
      feed_kg: kgQty ? kgQty.value : 0,
      feed_cost: feedCost,
      notes: `Dicatat via Chatbot: "${text}"`,
    });
  } else if (intent === 'sampling') {
    const countQty = quantities.find((q) => q.unit === 'ekor');
    const weightQty = quantities.find((q) => q.unit === 'gram') || quantities.find((q) => q.unit === 'kg');
    const lengthQty = quantities.find((q) => q.unit === 'cm');
    const avgWeightGram = weightQty
      ? weightQty.unit === 'kg'
        ? weightQty.value * 1000
        : weightQty.value
      : 0;
    if (!avgWeightGram) missingFields.push('avg_weight_gram');

    Object.assign(payload, {
      record_type: 'sampling',
      sampling_date: dateStr,
      sample_count: countQty ? Math.round(countQty.value) : 20,
      avg_weight_gram: avgWeightGram,
      avg_length_cm: lengthQty ? lengthQty.value : 0,
      notes: `Dicatat via Chatbot: "${text}"`,
    });
  } else if (intent === 'mortality') {
    const deadQty = quantities.find((q) => q.unit === 'ekor') || quantities[0];
    if (!deadQty) missingFields.push('dead_count');
    const causeMatch = combinedText.match(/\b(?:karena|akibat|sebab)\s+(.+?)(?=\s+kolam|$)/i);

    Object.assign(payload, {
      record_type: 'mortality',
      mortality_date: dateStr,
      dead_count: deadQty ? Math.round(deadQty.value) : 0,
      cause: causeMatch ? causeMatch[1].trim() : 'Dilaporkan via Chatbot',
      notes: `Dicatat via Chatbot: "${text}"`,
    });
  } else if (intent === 'harvest') {
    const kgQty = quantities.find((q) => q.unit === 'kg') || quantities[0];
    const fishQty = quantities.find((q) => q.unit === 'ekor');
    const pricePerKgEntry = currencies.find((c) => c.perKg) || currencies[0];
    if (!kgQty) missingFields.push('total_weight_kg');
    if (!pricePerKgEntry) missingFields.push('price_per_kg');

    const weightKg = kgQty ? kgQty.value : 0;
    const pricePerKg = pricePerKgEntry ? pricePerKgEntry.value : 0;
    Object.assign(payload, {
      record_type: 'harvest',
      harvest_date: dateStr,
      fish_count: fishQty ? Math.round(fishQty.value) : 0,
      total_weight_kg: weightKg,
      price_per_kg: pricePerKg,
      total_revenue: Math.round(weightKg * pricePerKg),
      notes: `Dicatat via Chatbot: "${text}"`,
    });
  } else if (intent === 'sale') {
    const kgQty = quantities.find((q) => q.unit === 'kg') || quantities[0];
    const fishQty = quantities.find((q) => q.unit === 'ekor');
    const pricePerKgEntry = currencies.find((c) => c.perKg) || currencies[0];
    const buyerMatch = combinedText.match(/\b(?:ke|pembeli)\s+([a-z0-9\s.]+?)(?=\s+harga|\s+kolam|\s+rp|\s+\d|$)/i);
    if (!kgQty) missingFields.push('weight_kg');
    if (!pricePerKgEntry) missingFields.push('price_per_kg');

    const weightKg = kgQty ? kgQty.value : 0;
    const pricePerKg = pricePerKgEntry ? pricePerKgEntry.value : 0;
    Object.assign(payload, {
      record_type: 'sale',
      sale_date: dateStr,
      buyer_name: buyerMatch ? buyerMatch[1].trim() : 'Pembeli Langsung',
      fish_count: fishQty ? Math.round(fishQty.value) : 0,
      weight_kg: weightKg,
      price_per_kg: pricePerKg,
      total_payment: Math.round(weightKg * pricePerKg),
      notes: `Dicatat via Chatbot: "${text}"`,
    });
  }

  if (missingFields.length > 0) {
    const prompts = [];
    if (missingFields.includes('pond')) {
      prompts.push(
        warnings[0] || 'Sebutkan nama kolam yang dimaksud (contoh: "kolam B1").'
      );
    }
    if (missingFields.includes('cycle')) {
      prompts.push(warnings[0]);
    }
    if (missingFields.includes('amount')) prompts.push('Berapa nominal biayanya? (contoh: "Rp100.000")');
    if (missingFields.includes('feed_kg')) prompts.push('Berapa jumlah pakan dalam kg? (contoh: "5 kg")');
    if (missingFields.includes('avg_weight_gram')) prompts.push('Berapa berat rata-rata ikan (gram)?');
    if (missingFields.includes('dead_count')) prompts.push('Berapa jumlah ikan yang mati (ekor)?');
    if (missingFields.includes('total_weight_kg') || missingFields.includes('weight_kg')) {
      prompts.push('Berapa berat total ikan (kg)?');
    }
    if (missingFields.includes('price_per_kg')) prompts.push('Berapa harga per kg? (contoh: "28000/kg")');

    return {
      status: 'needs_clarification',
      missing_fields: missingFields,
      payload,
      reply: `Informasi belum lengkap:\n${prompts.map((p) => `• ${p}`).join('\n')}\n\nSilakan balas pesan untuk melengkapi.`,
      summary_text: '',
    };
  }

  const summaryText = extractPondSummaryLine(payload);
  return {
    status: 'awaiting_confirmation',
    missing_fields: [],
    payload,
    summary_text: summaryText,
    reply: `Ringkasan pencatatan siap disimpan:\n\n${summaryText}\n\nKetuk "Konfirmasi & Simpan" atau balas "ya" untuk menyimpan ke database.`,
  };
}

module.exports = {
  parseAquacultureMessage,
};
