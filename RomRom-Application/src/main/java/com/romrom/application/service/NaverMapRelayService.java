package com.romrom.application.service;

import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.ErrorCode;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 네이버 지도 REST 중계: 역지오코딩(JSON 그대로), 정적 지도(이미지)
 * 좌표만 받고 나머지 요청 값은 서버 고정 (임의 요청 중계 방지)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NaverMapRelayService {

  private static final String REVERSE_GEOCODE_URL = "https://maps.apigw.ntruss.com/map-reversegeocode/v2/gc";
  private static final String STATIC_MAP_URL = "https://maps.apigw.ntruss.com/map-static/v2/raster";

  private final OkHttpClient okHttpClient;

  @Value("${naver-map.client-id:}")
  private String clientId;
  @Value("${naver-map.client-secret:}")
  private String clientSecret;

  public byte[] reverseGeocode(double latitude, double longitude) {
    validateCoordinate(latitude, longitude);
    return fetch(HttpUrl.get(REVERSE_GEOCODE_URL).newBuilder()
        .addQueryParameter("coords", longitude + "," + latitude)
        .addQueryParameter("orders", "legalcode")
        .addQueryParameter("output", "json")
        .build());
  }

  // 채팅 위치 말풍선용 고정 크기 지도 (앱 표시 264x176의 2배)
  public byte[] staticMap(double latitude, double longitude) {
    validateCoordinate(latitude, longitude);
    return fetch(HttpUrl.get(STATIC_MAP_URL).newBuilder()
        .addQueryParameter("w", "528")
        .addQueryParameter("h", "352")
        .addQueryParameter("center", longitude + "," + latitude)
        .addQueryParameter("level", "15")
        .addQueryParameter("markers", "type:d|size:mid|color:0xFFC300|pos:" + longitude + " " + latitude)
        .build());
  }

  private void validateCoordinate(double latitude, double longitude) {
    boolean isValid = Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180;
    if (!isValid) {
      throw new CustomException(ErrorCode.INVALID_REQUEST);
    }
  }

  private byte[] fetch(HttpUrl naverUrl) {
    if (!StringUtils.hasText(clientId) || !StringUtils.hasText(clientSecret)) {
      log.warn("[naver map] naver-map is not configured");
      throw new CustomException(ErrorCode.NAVER_MAP_API_ERROR);
    }
    Request naverRequest = new Request.Builder()
        .url(naverUrl)
        .addHeader("X-NCP-APIGW-API-KEY-ID", clientId)
        .addHeader("X-NCP-APIGW-API-KEY", clientSecret)
        .build();
    try (Response naverResponse = okHttpClient.newCall(naverRequest).execute()) {
      if (!naverResponse.isSuccessful() || naverResponse.body() == null) {
        log.warn("[naver map] naver rejected : status={}", naverResponse.code());
        throw new CustomException(ErrorCode.NAVER_MAP_API_ERROR);
      }
      return naverResponse.body().bytes();
    } catch (IOException ioException) {
      log.warn("[naver map] naver call failed : {}", ioException.getClass().getSimpleName());
      throw new CustomException(ErrorCode.NAVER_MAP_API_ERROR);
    }
  }
}
