package com.romrom.storage.service;

import com.romrom.common.storage.ImageReferenceSource;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 회원 요청으로 파일을 지울 수 있는지 판단: 업로드 기록 + 도메인별 참조
 */
@Component
@RequiredArgsConstructor
public class ImageDeletionGuard {

  private final ImageUploadOwnerStore imageUploadOwnerStore;
  private final List<ImageReferenceSource> imageReferenceSources;

  // 직접 삭제 요청: 내가 올렸거나 내가 참조 중이고, 다른 소유자의 참조가 없음 (소유 불명 > 거부)
  public boolean canDeleteOnRequest(String fileName, UUID memberId) {
    Optional<UUID> uploaderMemberId = imageUploadOwnerStore.findUploaderId(fileName);
    if (uploaderMemberId.filter(uploader -> !uploader.equals(memberId)).isPresent()) {
      return false;
    }
    Set<UUID> referenceOwnerIds = findReferenceOwnerIds(fileName);
    if (referenceOwnerIds.stream().anyMatch(ownerId -> !ownerId.equals(memberId))) {
      return false;
    }
    return uploaderMemberId.isPresent() || referenceOwnerIds.contains(memberId);
  }

  // 내 데이터에서 빠진 파일 정리: 남의 업로드가 아니고 참조가 하나도 없음
  public boolean canDeleteAfterRemoval(String fileName, UUID memberId) {
    boolean isUploadedByOther = imageUploadOwnerStore.findUploaderId(fileName)
        .filter(uploader -> !uploader.equals(memberId))
        .isPresent();
    return !isUploadedByOther && findReferenceOwnerIds(fileName).isEmpty();
  }

  // 어느 도메인도 참조하지 않는 파일 (고아 이미지 정리)
  public boolean isUnreferenced(String fileName) {
    return findReferenceOwnerIds(fileName).isEmpty();
  }

  private Set<UUID> findReferenceOwnerIds(String fileName) {
    return imageReferenceSources.stream()
        .flatMap(referenceSource -> referenceSource.findOwnerIds(fileName).stream())
        .collect(Collectors.toSet());
  }
}
