package com.romrom.application.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.romrom.chat.entity.mongo.ChatMessage;
import com.romrom.item.repository.postgres.ItemImageRepository;
import com.romrom.member.repository.MemberRepository;
import com.romrom.notification.repository.AnnouncementRepository;
import com.romrom.notification.repository.HomePopupRepository;
import com.romrom.notification.repository.PushCampaignRepository;
import com.romrom.storage.properties.MinioProperties;
import com.romrom.storage.service.MinIoFileServiceImpl;
import com.romrom.storage.util.MinioUtil;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 탈퇴 파일 삭제 범위: 우리 저장소 주소 + 다른 곳에서 참조하지 않는 파일만 (#881)
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WithdrawnMemberFileRemoverTest {

  private static final String MINIO_PREFIX = "https://minio.example.com/romrom/";
  private static final String OWN_URL = MINIO_PREFIX + "public/images/1700000000000_mine.webp";

  @Mock private MinioUtil minioUtil;
  @Mock private MessageChannel ftpDeleteChannel;
  @Mock private ItemImageRepository itemImageRepository;
  @Mock private MemberRepository memberRepository;
  @Mock private HomePopupRepository homePopupRepository;
  @Mock private AnnouncementRepository announcementRepository;
  @Mock private PushCampaignRepository pushCampaignRepository;
  @Mock private MongoTemplate mongoTemplate;

  private WithdrawnMemberFileRemover fileRemover;
  private final UUID memberId = UUID.randomUUID();

  @BeforeEach
  void setUp() {
    MinioProperties minioProperties = new MinioProperties();
    minioProperties.setEndpoint("https://minio.example.com");
    minioProperties.setBucket("romrom");
    fileRemover = new WithdrawnMemberFileRemover(new MinIoFileServiceImpl(minioUtil, minioProperties), minioUtil,
        minioProperties, ftpDeleteChannel, itemImageRepository, memberRepository,
        homePopupRepository, announcementRepository, pushCampaignRepository, mongoTemplate);
    ReflectionTestUtils.setField(fileRemover, "ftpDirectory", "/romrom/images");
    ReflectionTestUtils.setField(fileRemover, "ftpDomain", "https://files.example.com");
  }

  @Test
  @DisplayName("참조 없는 우리 저장소 파일 > 삭제")
  void deletesUnreferencedOwnFile() {
    fileRemover.delete(OWN_URL, memberId);

    verify(minioUtil).deleteFile("romrom", "public/images/1700000000000_mine.webp");
  }

  @Test
  @DisplayName("다른 물품 사진이 참조 > 삭제 안 함")
  void keepsFileReferencedByItemImage() {
    when(itemImageRepository.existsByImageUrlEndingWith("/1700000000000_mine.webp")).thenReturn(true);

    fileRemover.delete(OWN_URL, memberId);

    verify(minioUtil, never()).deleteFile(any(), any());
  }

  @Test
  @DisplayName("다른 회원 프로필이 참조 > 삭제 안 함")
  void keepsFileReferencedByProfile() {
    when(memberRepository.existsByProfileUrlEndingWith("/1700000000000_mine.webp")).thenReturn(true);

    fileRemover.delete(OWN_URL, memberId);

    verify(minioUtil, never()).deleteFile(any(), any());
  }

  @Test
  @DisplayName("다른 회원 채팅이 참조 > 삭제 안 함 (본인 메시지는 제외하고 조회)")
  void keepsFileReferencedByOthersChat() {
    ArgumentCaptor<Query> queryCaptor = ArgumentCaptor.forClass(Query.class);
    when(mongoTemplate.exists(queryCaptor.capture(), org.mockito.ArgumentMatchers.eq(ChatMessage.class))).thenReturn(true);

    fileRemover.delete(OWN_URL, memberId);

    verify(minioUtil, never()).deleteFile(any(), any());
    org.junit.jupiter.api.Assertions.assertTrue(queryCaptor.getValue().getQueryObject().containsKey("senderId"));
  }

  @Test
  @DisplayName("우리 저장소가 아닌 주소, 닮은 도메인, 경로 이탈 > 아무것도 삭제 안 함")
  void ignoresForeignAndUnsafeUrls() {
    fileRemover.delete("https://k.kakaocdn.net/profile.jpg", memberId);
    fileRemover.delete("https://files.example.com.evil.test/romrom/images/a.webp", memberId);
    fileRemover.delete("https://files.example.com/other/images/a.webp", memberId);
    fileRemover.delete(MINIO_PREFIX + "public/images/../secret/a.webp", memberId);
    fileRemover.delete(MINIO_PREFIX + "private/a.webp", memberId);
    fileRemover.delete(OWN_URL + "?v=1", memberId);

    verifyNoInteractions(minioUtil, ftpDeleteChannel);
  }

  @Test
  @DisplayName("FTP 파일 > 삭제 채널로 저장 경로 전달")
  void deletesOwnFtpFile() {
    when(ftpDeleteChannel.send(any())).thenReturn(true);
    ArgumentCaptor<Message<?>> messageCaptor = ArgumentCaptor.forClass(Message.class);

    fileRemover.delete("https://files.example.com/romrom/images/1700000000000_a.webp", memberId);

    verify(ftpDeleteChannel).send(messageCaptor.capture());
    org.junit.jupiter.api.Assertions.assertEquals("romrom/images/1700000000000_a.webp",
        messageCaptor.getValue().getHeaders().get("file_name"));
  }

  @Test
  @DisplayName("저장소 삭제 실패 > 예외 전달 (재시도 대상)")
  void propagatesStorageFailure() {
    doThrow(new IllegalStateException("minio down")).when(minioUtil).deleteFile(any(), any());

    assertThrows(IllegalStateException.class, () -> fileRemover.delete(OWN_URL, memberId));
  }
}
