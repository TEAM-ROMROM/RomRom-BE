package com.romrom.web.controller.api;

import com.romrom.application.service.NaverMapRelayService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// @LogMonitor 미사용: 좌표(위치 정보)와 이미지 본문을 로그에 남기지 않음
@RestController
@RequiredArgsConstructor
@Tag(name = "지도 API", description = "네이버 지도 중계")
@RequestMapping("/api/map")
public class MapController implements MapControllerDocs {

  private static final Duration STATIC_MAP_CACHE_DURATION = Duration.ofDays(7);

  private final NaverMapRelayService naverMapRelayService;

  @Override
  @GetMapping("/reverse-geocode")
  public ResponseEntity<byte[]> reverseGeocode(
      @RequestParam("latitude") double latitude, @RequestParam("longitude") double longitude) {
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_JSON)
        .body(naverMapRelayService.reverseGeocode(latitude, longitude));
  }

  @Override
  @GetMapping("/static")
  public ResponseEntity<byte[]> staticMap(
      @RequestParam("latitude") double latitude, @RequestParam("longitude") double longitude) {
    return ResponseEntity.ok()
        .contentType(MediaType.IMAGE_PNG)
        .cacheControl(CacheControl.maxAge(STATIC_MAP_CACHE_DURATION).cachePrivate())
        .body(naverMapRelayService.staticMap(latitude, longitude));
  }
}
