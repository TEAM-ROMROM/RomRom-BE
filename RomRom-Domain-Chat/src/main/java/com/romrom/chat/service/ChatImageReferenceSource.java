package com.romrom.chat.service;

import com.romrom.common.storage.ImageReferenceSource;
import com.romrom.chat.repository.mongo.ChatMessageRepository;
import java.util.regex.Pattern;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 이미지 참조: 채팅 사진 (보낸 사람 소유)
 */
@Component
@RequiredArgsConstructor
public class ChatImageReferenceSource implements ImageReferenceSource {

  private final ChatMessageRepository chatMessageRepository;

  @Override
  public Set<UUID> findOwnerIds(String fileName) {
    return chatMessageRepository.findByImageUrlsMatching(Pattern.quote("/" + fileName) + "$").stream()
        .map(chatMessage -> chatMessage.getSenderId() != null ? chatMessage.getSenderId() : SYSTEM_OWNER_ID)
        .collect(Collectors.toSet());
  }
}
