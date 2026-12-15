package com.romrom.chat.repository.mongo;

import org.springframework.data.mongodb.repository.Query;
import com.romrom.chat.entity.mongo.ChatMessage;
import com.romrom.chat.entity.mongo.MessageType;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.mongodb.repository.Aggregation;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ChatMessageRepository extends MongoRepository<ChatMessage, String>, ChatMessageRepositoryCustom {
  Slice<ChatMessage> findByChatRoomIdOrderByCreatedDateDesc(UUID chatRoomId, Pageable pageable);
  // 아카이브/관리자 상세 조회용 전체 메시지 (시간순)
  List<ChatMessage> findByChatRoomIdOrderByCreatedDateAsc(UUID chatRoomId);
  Optional<ChatMessage> findFirstByChatRoomIdAndTypeInOrderByCreatedDateDesc(UUID chatRoomId, Collection<MessageType> types);
  void deleteByChatRoomId(UUID chatRoomId);

  /**
   * (N+1 방지용 배치 쿼리)
   * 주어진 채팅방 ID 목록(chatRoomIds)에 대해,
   * 각 채팅방의 가장 최신 메시지 1개씩을 조회합니다.
   *
   * @param chatRoomIds 조회할 채팅방 ID 리스트
   * @return 각 채팅방의 가장 최신 ChatMessage 리스트
   */
  @Aggregation(pipeline = {
      "{ '$match': { 'chatRoomId': { '$in': ?0 } } }", // 1. ID 목록으로 필터링
      "{ '$sort': { 'createdDate': -1 } }",           // 2. 최신순 정렬
      "{ '$group': { " +                         // 3. chatRoomId로 그룹화
          "'_id': '$chatRoomId', " +
          "'lastMessage': { '$first': '$$ROOT' } " + // 4. 각 그룹의 첫 번째(가장 최신) 문서 선택
          "}}",
      "{ '$replaceRoot': { 'newRoot': '$lastMessage' } }" // 5. 루트 문서를 lastMessage로 교체
  })
  List<ChatMessage> findLatestMessageForChatRooms(List<UUID> chatRoomIds);

  List<ChatMessage> findAllBySenderId(UUID senderId);
  // 파일 삭제 권한 확인: 주소가 정규식과 일치하는 사진 메시지
  @Query("{ 'imageUrls': { '$regex': ?0 } }")
  List<ChatMessage> findByImageUrlsMatching(String imageUrlRegex);
}
