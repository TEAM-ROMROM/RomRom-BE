package com.romrom.item.service;

import com.romrom.common.storage.ImageReferenceSource;
import com.romrom.item.repository.postgres.ItemImageRepository;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 이미지 참조: 물품 사진 (삭제 처리한 물품 포함)
 */
@Component
@RequiredArgsConstructor
public class ItemImageReferenceSource implements ImageReferenceSource {

  private final ItemImageRepository itemImageRepository;

  @Override
  public Set<UUID> findOwnerIds(String fileName) {
    return itemImageRepository.findAllByImageUrlEndingWith("/" + fileName).stream()
        .map(itemImage -> itemImage.getItem().getMember().getMemberId())
        .collect(Collectors.toSet());
  }
}
