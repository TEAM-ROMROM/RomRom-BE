package com.romrom.notification.service;

import com.romrom.common.storage.ImageReferenceSource;
import com.romrom.notification.repository.AnnouncementRepository;
import com.romrom.notification.repository.HomePopupRepository;
import com.romrom.notification.repository.PushCampaignRepository;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 이미지 참조: 홈 팝업·공지·푸시 캠페인 (운영 소유)
 */
@Component
@RequiredArgsConstructor
public class NotificationImageReferenceSource implements ImageReferenceSource {

  private final HomePopupRepository homePopupRepository;
  private final AnnouncementRepository announcementRepository;
  private final PushCampaignRepository pushCampaignRepository;

  @Override
  public Set<UUID> findOwnerIds(String fileName) {
    String urlSuffix = "/" + fileName;
    boolean isUsedByOperation = homePopupRepository.existsByImageUrlEndingWith(urlSuffix)
        || announcementRepository.existsByImageUrlEndingWith(urlSuffix)
        || pushCampaignRepository.existsByImageUrlEndingWith(urlSuffix);
    return isUsedByOperation ? Set.of(SYSTEM_OWNER_ID) : Set.of();
  }
}
