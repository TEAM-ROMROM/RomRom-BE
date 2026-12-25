package com.romrom.web.controller.api;

import com.romrom.ai.service.CategoryMatchingService;
import com.romrom.auth.dto.CustomUserDetails;
import com.romrom.item.dto.ItemRequest;
import com.romrom.item.dto.ItemResponse;
import com.romrom.item.dto.PublicItemResponse;
import com.romrom.item.entity.postgres.Item;
import com.romrom.item.service.ItemPromotionService;
import com.romrom.item.service.ItemQueryService;
import com.romrom.item.service.ItemSearchService;
import com.romrom.item.service.ItemService;
import com.romrom.report.service.ReportService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import me.suhsaechan.suhlogger.annotation.LogMonitor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/item")
@RequiredArgsConstructor
@Tag(
    name = "물품 API",
    description = "물품 관련 API 제공"
)
public class ItemController implements ItemControllerDocs, ItemSearchControllerDocs, ItemPromotionControllerDocs {

  private final ItemService itemService;
  private final ItemQueryService itemQueryService;
  private final ItemSearchService itemSearchService;
  private final ItemPromotionService itemPromotionService;
  private final ReportService reportService;
  private final CategoryMatchingService categoryMatchingService;

  @Override
  @PostMapping(value = "/post", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<ItemResponse> postItem(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request) {
    request.setMember(customUserDetails.getMember());
    return ResponseEntity.ok(itemService.postItem(request));
  }

  @Override
  @PostMapping(value = "/get", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<ItemResponse> getItemDetail(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request) {
    request.setMember(customUserDetails.getMember());
    ItemResponse response = itemQueryService.getItemDetail(request);

    // 본인 물품이 아닐 때만 신고 여부 확인
    if (!request.getMember().getMemberId().equals(response.getItem().getMember().getMemberId())) {
      response.getItem().setIsReported(reportService.isItemReportedByMember(
          request.getItemId(), request.getMember().getMemberId()));
    } else {
      response.getItem().setIsReported(false);
    }

    return ResponseEntity.ok(response);
  }

  @Override
  @GetMapping(value = "/public/get")
  @LogMonitor
  public ResponseEntity<PublicItemResponse> getPublicItemDetail(
      @RequestParam("itemId") UUID itemId) {
    return ResponseEntity.ok(itemQueryService.getPublicItemDetail(itemId));
  }

  @Override
  @PostMapping(value = "/get/my", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<ItemResponse> getMyItems(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request) {
    request.setMember(customUserDetails.getMember());
    return ResponseEntity.ok(itemQueryService.getMyItemsFetchJoinMemberDesc(request));
  }

  @Override
  @PostMapping(value = "/get/member", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<ItemResponse> getMemberItems(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request) {
    request.setMember(customUserDetails.getMember());
    return ResponseEntity.ok(itemQueryService.getMemberItemsByMemberId(request));
  }

  @Override
  @PostMapping(value = "/list/get", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<ItemResponse> getItemList(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request) {
    request.setMember(customUserDetails.getMember());
    ItemResponse response = itemQueryService.getItemList(request);

    // 페이지 내 물품들의 신고·좋아요 여부 배치 조회 (#858)
    List<UUID> itemIds = response.getItemPage().getContent().stream()
        .map(Item::getItemId)
        .toList();
    UUID memberId = request.getMember().getMemberId();
    Set<UUID> reportedItemIds = reportService.getReportedItemIds(memberId, itemIds);
    Set<UUID> likedItemIds = itemQueryService.findLikedItemIds(memberId, itemIds);

    // 각 Item에 isReported·isLiked 세팅
    response.getItemPage().getContent().forEach(item -> {
      item.setIsReported(reportedItemIds.contains(item.getItemId()));
      item.setIsLiked(likedItemIds.contains(item.getItemId()));
    });

    return ResponseEntity.ok(response);
  }

  @Override
  @PostMapping(value = "/search", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<ItemResponse> searchItems(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request) {
    request.setMember(customUserDetails.getMember());
    // 내가 신고한 물품은 검색 결과에서 제외 (페이지 크기 유지 위해 쿼리 단계에서 제외)
    UUID memberId = request.getMember().getMemberId();
    Set<UUID> reportedItemIds = reportService.getAllReportedItemIds(memberId);
    ItemResponse response = itemSearchService.searchItems(request, reportedItemIds);

    // 검색 결과 좋아요 여부 배치 조회 (피드 목록과 동일)
    List<UUID> itemIds = response.getItemPage().getContent().stream()
        .map(Item::getItemId)
        .toList();
    Set<UUID> likedItemIds = itemQueryService.findLikedItemIds(memberId, itemIds);
    response.getItemPage().getContent().forEach(item -> item.setIsLiked(likedItemIds.contains(item.getItemId())));

    return ResponseEntity.ok(response);
  }

  @Override
  @PostMapping(value = "/edit", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<Void> updateItem(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request) {
    request.setMember(customUserDetails.getMember());
    itemService.updateItem(request);
    return ResponseEntity.ok().build();
  }

  @Override
  @PostMapping(value = "/delete", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<ItemResponse> deleteItem(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request) {
    request.setMember(customUserDetails.getMember());
    itemService.deleteItem(request);
    return ResponseEntity.ok().build();
  }

  @Override
  @PostMapping(value = "/price/predict", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<Integer> getItemPrice(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request) {
    request.setMember(customUserDetails.getMember());
    return ResponseEntity.ok(itemService.predictItemPrice(request));
  }

  @Override
  @PostMapping(value = "/like/post", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<ItemResponse> postLike(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request) {
    request.setMember(customUserDetails.getMember());
    return ResponseEntity.ok(itemService.likeOrUnlikeItem(request));
  }

  @Override
  @PostMapping(value = "/like/get", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<ItemResponse> getLikedItems(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request) {
    request.setMember(customUserDetails.getMember());
    return ResponseEntity.ok(itemQueryService.getLikedItems(request));
  }

  @Override
  @PostMapping(value = "/category/match", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<ItemResponse> matchItemCategories(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request) {
    request.setMember(customUserDetails.getMember());
    return ResponseEntity.ok(ItemResponse.builder()
        .recommendedCategories(categoryMatchingService.matchTopCategories(request.getItemName()))
        .build());
  }

  @Override
  @PostMapping(value = "/status/update", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<ItemResponse> updateTradeStatus(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request
  ) {
    request.setMember(customUserDetails.getMember());
    return ResponseEntity.ok(itemService.updateItemStatus(request));
  }

  @Override
  @PostMapping(value = "/hide/post", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<Void> hideItem(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request
  ) {
    request.setMember(customUserDetails.getMember());
    itemService.hideItem(request);
    return ResponseEntity.ok().build();
  }

  @Override
  @PostMapping(value = "/hide/delete", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<Void> unhideItem(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request
  ) {
    request.setMember(customUserDetails.getMember());
    itemService.unhideItem(request);
    return ResponseEntity.ok().build();
  }

  @Override
  @PostMapping(value = "/promote", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<ItemResponse> promoteItem(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request
  ) {
    request.setMember(customUserDetails.getMember());
    return ResponseEntity.ok(itemPromotionService.activatePromotion(request));
  }

  @Override
  @PostMapping(value = "/promote/eligibility", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @LogMonitor
  public ResponseEntity<ItemResponse> getPromotionEligibility(
      @AuthenticationPrincipal CustomUserDetails customUserDetails,
      @ModelAttribute ItemRequest request
  ) {
    request.setMember(customUserDetails.getMember());
    return ResponseEntity.ok(itemPromotionService.getPromotionEligibility(request));
  }
}
