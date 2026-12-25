package com.romrom.item.dto;

import com.romrom.common.constant.AccountStatus;
import com.romrom.common.constant.TradeReviewRating;
import com.romrom.common.constant.TradeReviewTag;
import com.romrom.item.entity.postgres.TradeReview;
import com.romrom.member.entity.Member;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.Builder;
import lombok.Getter;

/**
 * 받은 후기 1건 응답 (#937): 화면이 쓰는 값만 (필드 이름은 배포된 앱이 읽는 그대로)
 * 거래 요청·작성자 계정 정보는 담지 않음
 */
@Getter
@Builder
public class TradeReviewResponse {

  private final UUID tradeReviewId;
  private final Reviewer reviewerMember;
  private final TradeReviewRating tradeReviewRating;
  private final List<TradeReviewTag> tradeReviewTags;
  private final String reviewComment;
  private final LocalDateTime createdDate;
  private final LocalDateTime updatedDate;

  /** 후기 작성자 표시 정보: 이름, 사진, 계정 상태(탈퇴 표시), 동네 */
  @Getter
  @Builder
  public static class Reviewer {

    private final UUID memberId;
    private final String nickname;
    private final String profileUrl;
    private final AccountStatus accountStatus;
    private final String locationAddress; // "광진구 화양동" 형식 (미등록 > null)
  }

  /** 후기 + 작성자 동네 > 응답 */
  public static TradeReviewResponse from(TradeReview tradeReview, String reviewerLocationAddress) {
    Member reviewerMember = tradeReview.getReviewerMember();
    return TradeReviewResponse.builder()
        .tradeReviewId(tradeReview.getTradeReviewId())
        .reviewerMember(Reviewer.builder()
            .memberId(reviewerMember.getMemberId())
            .nickname(reviewerMember.getNickname())
            .profileUrl(reviewerMember.getProfileUrl())
            .accountStatus(reviewerMember.getAccountStatus())
            .locationAddress(reviewerLocationAddress)
            .build())
        .tradeReviewRating(tradeReview.getTradeReviewRating())
        // 지연 로딩 목록을 트랜잭션 안에서 복사
        .tradeReviewTags(tradeReview.getTradeReviewTags() == null
            ? List.of() : List.copyOf(tradeReview.getTradeReviewTags()))
        .reviewComment(tradeReview.getReviewComment())
        .createdDate(tradeReview.getCreatedDate())
        .updatedDate(tradeReview.getUpdatedDate())
        .build();
  }
}
