package com.romrom.web.controller.api;

import com.romrom.auth.dto.CustomUserDetails;
import com.romrom.common.dto.Author;
import com.romrom.item.dto.TradeResponse;
import com.romrom.member.dto.MemberRequest;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import me.suhsaechan.suhapilog.annotation.ApiChangeLog;
import me.suhsaechan.suhapilog.annotation.ApiChangeLogs;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * 회원 탈퇴 API 문서: 탈퇴, 탈퇴 전 진행 중 거래 조회 (MemberControllerDocs 분리, #862)
 */
public interface MemberWithdrawalControllerDocs {

  @ApiChangeLogs({
      @ApiChangeLog(date = "2026.12.15", author = Author.SUHSAECHAN, issueNumber = 881, description = "탈퇴 시 법정 보관 대상 외 개인정보 파기·비식별"),
      @ApiChangeLog(date = "2026.11.05", author = Author.SUHSAECHAN, issueNumber = 862, description = "탈퇴 사유(withdrawalReason·withdrawalReasonDetail, 선택) 수집, 진행 중 거래 자동 CANCELED, 탈퇴 기록 저장"),
      @ApiChangeLog(date = "2025.04.04", author = Author.BAEKJIHOON, issueNumber = 69, description = "@SoftDelete 제거 및 수동 softDelete 구현"),
      @ApiChangeLog(date = "2025.03.27", author = Author.BAEKJIHOON, issueNumber = 69, description = "회원 탈퇴 init"),
  })
  @Operation(
      summary = "회원 탈퇴",
      description = """
            ## 인증(JWT): **필요**

            ## 요청 파라미터 (MemberRequest, 전부 선택 — 구버전 앱처럼 미전송해도 탈퇴 진행)
            - **`withdrawalReason`**: 탈퇴 사유 `RARELY_USED`, `NO_WANTED_ITEMS`, `UNSATISFYING_TRADE`, `INCONVENIENT_SERVICE`, `PRIVACY_CONCERN`, `OTHER`
            - **`withdrawalReasonDetail`**: 상세 사유 (앞뒤 공백 제거, 최대 500자)

            ## 처리 로직
            0. 진행 중 거래(PENDING·CHATTING·TRADE_COMPLETE_REQUESTED, 보낸·받은 요청 모두) CANCELED + 탈퇴 기록 저장 (사유 미전송이면 사유 null)
            1. 파기: 푸시 토큰, 알림 기록, 차단, 조회·관심·롬업 이력, 위치, 선호 카테고리, 키워드 알림
            2. 물품: 삭제 표시 + 설명·거래 위치·사진 삭제 (물품명·카테고리는 상대방 교환 내역용 유지)
            3. 회원 행: 회원 ID·닉네임만 유지 (이메일, 로그인 식별자·방식, 프로필 사진 등 삭제), 인증 토큰 비활성화
            4. 커밋 후 정리 작업 (실패하면 끝날 때까지 자동 재시도, 5일 넘게 남으면 오류 로그로 알림)
               - 채팅방 나가기, AI 처리 기록·좋아요 이력·제재 이력 삭제, 채팅 사진과 위치·파일·Firebase 계정 삭제
               - 다른 회원이 함께 쓰는 파일은 삭제하지 않음
               - 접속 기록은 3개월이 안 된 로그인 시각·IP만 분리 보관 후 자동 삭제 (통신비밀보호법 시행령 제41조)
            5. 나를 대상으로 한 신고는 탈퇴 후 1년 보관 뒤 자동 삭제
            6. 강제 탈퇴일 때만 재가입 차단용 암호화 식별값을 1년 보관 (자발적 탈퇴는 남기지 않음)

            ## 반환값
            - 성공 시 상태코드 200 (OK)와 빈 응답 본문

            ## 에러코드
            - **`TOO_LONG_WITHDRAWAL_REASON_DETAIL`**: 상세 사유 500자 초과
            - **`INVALID_MEMBER`**: 유효하지 않은 회원 정보입니다.
            - **`UNAUTHORIZED`**: 인증이 필요한 요청입니다.
          """
  )
  ResponseEntity<Void> deleteMember(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute MemberRequest request,
      HttpServletRequest httpServletRequest);

  @ApiChangeLogs({
      @ApiChangeLog(date = "2026.11.05", author = Author.SUHSAECHAN, issueNumber = 862, description = "탈퇴 전 진행 중 거래 조회 신규"),
  })
  @Operation(
      summary = "탈퇴 전 진행 중 거래 조회",
      description = """
            ## 인증(JWT): **필요**

            ## 요청 파라미터
            - 없음 (JWT로 회원 식별)

            ## 반환값 (TradeResponse)
            - **`ongoingTradeRequestHistories`**: 탈퇴 시 취소되는 진행 중 거래 목록 (최신순)
              - 대상: 내가 보낸·받은 요청 중 `PENDING`, `CHATTING`, `TRADE_COMPLETE_REQUESTED`
              - 각 항목은 거래 요청 조회와 같은 형태 (`takeItem`, `giveItem`, `tradeStatus` 등)
            - 비어 있으면 진행 중 거래 없음

            ## 설명
            - 앱은 목록이 있으면 탈퇴 전 확인 안내를 띄우고, 확인 시 `/api/members/delete` 호출 (서버가 자동 취소)
          """
  )
  ResponseEntity<TradeResponse> getOngoingTradesBeforeWithdrawal(
      @AuthenticationPrincipal CustomUserDetails customUserDetails);
}
