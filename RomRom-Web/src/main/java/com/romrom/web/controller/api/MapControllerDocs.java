package com.romrom.web.controller.api;

import com.romrom.common.dto.Author;
import io.swagger.v3.oas.annotations.Operation;
import me.suhsaechan.suhapilog.annotation.ApiChangeLog;
import me.suhsaechan.suhapilog.annotation.ApiChangeLogs;
import org.springframework.http.ResponseEntity;

public interface MapControllerDocs {

  @ApiChangeLogs({
      @ApiChangeLog(date = "2026.12.24", author = Author.SUHSAECHAN, issueNumber = 933, description = "좌표 > 주소 조회를 서버가 처리"),
  })
  @Operation(
      summary = "좌표 > 주소 (역지오코딩)",
      description = """
      ## 인증(JWT): **필요**

      ## 요청 파라미터
      - **`latitude`**, **`longitude`** (Double, 필수)

      ## 반환값
      - 네이버 역지오코딩 응답 JSON 그대로 (orders=legalcode)

      ## 에러코드
      - INVALID_REQUEST (400): 좌표 범위 오류
      - NAVER_MAP_API_ERROR (502): 네이버 호출 실패
      - TOO_MANY_REQUESTS (429): 회원당 분당 120회 초과
      """
  )
  ResponseEntity<byte[]> reverseGeocode(double latitude, double longitude);

  @ApiChangeLogs({
      @ApiChangeLog(date = "2026.12.24", author = Author.SUHSAECHAN, issueNumber = 933, description = "정적 지도 이미지를 서버가 처리"),
  })
  @Operation(
      summary = "정적 지도 이미지",
      description = """
      ## 인증(JWT): **필요**

      ## 요청 파라미터
      - **`latitude`**, **`longitude`** (Double, 필수): 중심·마커 좌표

      ## 반환값
      - 528x352 지도 이미지 (7일 캐시)

      ## 에러코드
      - INVALID_REQUEST (400), NAVER_MAP_API_ERROR (502), TOO_MANY_REQUESTS (429)
      """
  )
  ResponseEntity<byte[]> staticMap(double latitude, double longitude);
}
