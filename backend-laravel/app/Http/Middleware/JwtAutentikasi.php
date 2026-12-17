<?php

namespace App\Http\Middleware;

use App\Support\ApiResponse;
use Closure;
use Illuminate\Http\Request;
use Symfony\Component\HttpFoundation\Response;
use Tymon\JWTAuth\Exceptions\JWTException;
use Tymon\JWTAuth\Exceptions\TokenBlacklistedException;
use Tymon\JWTAuth\Exceptions\TokenExpiredException;
use Tymon\JWTAuth\Exceptions\TokenInvalidException;
use Tymon\JWTAuth\Facades\JWTAuth;

class JwtAutentikasi
{
    public function handle(Request $request, Closure $next): Response
    {
        try {
            $pengguna = JWTAuth::parseToken()->authenticate();

            if (!$pengguna) {
                return ApiResponse::gagal('Pengguna tidak ditemukan atau sesi tidak valid', 401);
            }
        } catch (TokenExpiredException $e) {
            return ApiResponse::gagal('Token autentikasi telah kedaluwarsa, silakan masuk kembali', 401);
        } catch (TokenBlacklistedException $e) {
            return ApiResponse::gagal('Sesi telah berakhir (token sudah dicabut), silakan masuk kembali', 401);
        } catch (TokenInvalidException $e) {
            return ApiResponse::gagal('Token autentikasi tidak valid', 401);
        } catch (JWTException $e) {
            return ApiResponse::gagal('Token autentikasi tidak ditemukan', 401);
        }

        return $next($request);
    }
}
