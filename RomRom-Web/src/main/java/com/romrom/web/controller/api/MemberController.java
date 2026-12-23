package com.romrom.web.controller.api;

import com.romrom.application.service.MemberApplicationService;
import com.romrom.auth.dto.CustomUserDetails;
import com.romrom.item.dto.TradeResponse;
import com.romrom.member.dto.MemberKeywordAlertRequest;
import com.romrom.member.dto.MemberKeywordAlertResponse;
import com.romrom.member.dto.MemberRequest;
import com.romrom.member.dto.MemberResponse;
import com.romrom.member.service.MemberBlockService;
import com.romrom.member.service.MemberKeywordAlertService;
import com.romrom.member.service.MemberLocationService;
import com.romrom.member.service.MemberPresenceService;
import com.romrom.member.service.MemberService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import me.suhsaechan.suhlogger.annotation.LogMonitor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(
    name = "회원 API",
    description = "회원 관련 API 제공"
)
@RestController
@RequestMapping("/api/members")
@RequiredArgsConstructor
public class MemberController implements MemberControllerDocs, MemberWithdrawalControllerDocs, MemberBlockControllerDocs,
    MemberKeywordAlertControllerDocs {

  private final MemberService memberService;
  private final MemberLocationService memberLocationService;
  private final MemberBlockService memberBlockService;
  private final MemberApplicationService memberApplicationService;
  private final MemberPresenceService memberPresenceService;
  private final MemberKeywordAlertService memberKeywordAlertService;

  @Override
  @PostMapping(value = "/heartbeat", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<Void> updateHeartbeat(@AuthenticationPrincipal CustomUserDetails customUserDetails) {
    memberPresenceService.heartbeat(customUserDetails.getMember());
    return ResponseEntity.ok().build();
  }

  @Override
  @PostMapping(value = "/terms", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<MemberResponse> termsAgreement(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute MemberRequest request) {
    request.setMember(customUserDetails.getMember());
    return ResponseEntity.ok(memberApplicationService.saveTermsAgreement(request));
  }

  /**
   * 회원 선호 카테고리 저장 API
   * List<Integer> 형식으로 선호 카테고리 코드를 전송합니다.
   */
  @Override
  @PostMapping(value = "/post/category/preferences", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<Void> saveMemberItemCategories(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute MemberRequest request) {
    request.setMember(customUserDetails.getMember());
    memberService.saveMemberItemCategories(request);
    return ResponseEntity.status(HttpStatus.CREATED).build();
  }

  /**
   * 회원 위치정보 저장 API
   */
  @Override
  @PostMapping(value = "/post/location", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<Void> saveMemberLocation(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute MemberRequest request) {
    request.setMember(customUserDetails.getMember());
    memberLocationService.saveMemberLocation(request);
    return ResponseEntity.status(HttpStatus.CREATED).build();
  }

  /**
   * 저장한 동네 위치 삭제 API
   */
  @Override
  @PostMapping(value = "/delete/location")
  @LogMonitor
  public ResponseEntity<Void> deleteMemberLocation(
      @AuthenticationPrincipal CustomUserDetails customUserDetails) {
    memberLocationService.deleteMemberLocation(customUserDetails.getMember());
    return ResponseEntity.ok().build();
  }

  @Override
  @PostMapping(value = "/get")
  @LogMonitor
  public ResponseEntity<MemberResponse> getMemberInfo(
      @AuthenticationPrincipal CustomUserDetails customUserDetails) {
    return ResponseEntity.ok(memberService.getMemberInfo(customUserDetails.getMember()));
  }

  @Override
  @PostMapping(value = "/delete", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<Void> deleteMember(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute MemberRequest request,
      HttpServletRequest httpServletRequest) {
    request.setMember(customUserDetails.getMember());
    memberApplicationService.deleteMember(request, httpServletRequest);
    return ResponseEntity.ok().build();
  }

  @Override
  @PostMapping(value = "/withdrawal/ongoing-trades")
  @LogMonitor
  public ResponseEntity<TradeResponse> getOngoingTradesBeforeWithdrawal(
      @AuthenticationPrincipal CustomUserDetails customUserDetails) {
    return ResponseEntity.ok(memberApplicationService.getOngoingTradesBeforeWithdrawal(customUserDetails.getMember()));
  }

  @Override
  @PostMapping(value = "/post/search-radius", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<Void> saveSearchRadius(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute MemberRequest request) {
    request.setMember(customUserDetails.getMember());
    memberService.setSearchRadius(request);
    return ResponseEntity.status(HttpStatus.CREATED).build();
  }

  @Override
  @PostMapping(value = "/profile/update", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<Void> updateMemberProfile(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute MemberRequest request) {
    request.setMember(customUserDetails.getMember());
    memberService.updateMemberProfile(request);
    return ResponseEntity.status(HttpStatus.CREATED).build();
  }

  @Override
  @PostMapping(value = "/block/get")
  @LogMonitor
  public ResponseEntity<MemberResponse> getBlockedMembers(
      @AuthenticationPrincipal CustomUserDetails customUserDetails) {
    return ResponseEntity.ok(memberBlockService.getBlockedMemberList(customUserDetails.getMember().getMemberId()));
  }

  @Override
  @PostMapping(value = "/block/post", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<Void> postBlockMember(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute MemberRequest request) {
    request.setMember(customUserDetails.getMember());
    memberBlockService.blockMember(request);
    return ResponseEntity.status(HttpStatus.CREATED).build();
  }

  @Override
  @PostMapping(value = "/block/delete", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<Void> deleteBlockedMember(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute MemberRequest request) {
    request.setMember(customUserDetails.getMember());
    memberBlockService.unblockMember(request);
    return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
  }

  @Override
  @PostMapping(value = "/keyword-alert/get")
  @LogMonitor
  public ResponseEntity<MemberKeywordAlertResponse> getKeywordAlerts(
      @AuthenticationPrincipal CustomUserDetails customUserDetails) {
    return ResponseEntity.ok(memberKeywordAlertService.getKeywordAlerts(customUserDetails.getMember().getMemberId()));
  }

  @Override
  @PostMapping(value = "/keyword-alert/post", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<MemberKeywordAlertResponse> postKeywordAlert(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute MemberKeywordAlertRequest request) {
    request.setMember(customUserDetails.getMember());
    return ResponseEntity.ok(memberKeywordAlertService.registerKeywordAlert(request));
  }

  @Override
  @PostMapping(value = "/keyword-alert/delete", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<MemberKeywordAlertResponse> deleteKeywordAlert(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute MemberKeywordAlertRequest request) {
    request.setMember(customUserDetails.getMember());
    return ResponseEntity.ok(memberKeywordAlertService.deleteKeywordAlert(request));
  }
  
  @Override
  @PostMapping(value = "/get/profile", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<MemberResponse> getMemberProfile(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute MemberRequest request) {
    request.setMember(customUserDetails.getMember());
    return ResponseEntity.ok(memberService.getMemberInfoById(request));
  }

  @Override
  @PostMapping(value = "/notification/update", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<MemberResponse> updateMemberNotificationAgreed(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute MemberRequest request) {
    request.setMember(customUserDetails.getMember());
    return ResponseEntity.ok(memberService.updateNotificationAgreed(request));
  }
}
