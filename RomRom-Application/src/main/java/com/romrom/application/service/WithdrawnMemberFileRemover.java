package com.romrom.application.service;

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
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.integration.support.MessageBuilder;
import org.springframework.messaging.MessageChannel;
import org.springframework.stereotype.Component;

/**
 * 탈퇴 회원 파일 삭제: 우리 저장소 주소 확인 > 다른 곳 참조 확인 > 삭제
 * 실패는 예외로 전달 (정리 작업 재시도 대상), 삭제 대상이 아니면 아무것도 하지 않음 (#881)
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WithdrawnMemberFileRemover {

  // 업로드 파일명에 올 수 있는 문자 (글자, 숫자, 점, 밑줄) > 하위 경로·쿼리 차단
  private static final Pattern SAFE_FILE_NAME_PATTERN = Pattern.compile("[\\p{L}\\p{M}\\p{N}._]+");

  private final MinIoFileServiceImpl minIoFileService;
  private final MinioUtil minioUtil;
  private final MinioProperties minioProperties;
  private final MessageChannel ftpDeleteChannel;
  private final ItemImageRepository itemImageRepository;
  private final MemberRepository memberRepository;
  private final HomePopupRepository homePopupRepository;
  private final AnnouncementRepository announcementRepository;
  private final PushCampaignRepository pushCampaignRepository;
  private final MongoTemplate mongoTemplate;

  @Value("${file.dir}")
  private String ftpDirectory;

  @Value("${file.domain}")
  private String ftpDomain;

  public void delete(String fileUrl, UUID withdrawnMemberId) {
    // MinIO 주소
    String minioObjectName = minIoFileService.extractFilePath(fileUrl);
    if (minioObjectName != null) {
      if (isDeletable(minioObjectName, MinioUtil.PUBLIC_IMAGES_PATH, withdrawnMemberId)) {
        minioUtil.deleteFile(minioProperties.getBucket(), minioObjectName);
      }
      return;
    }

    // FTP 주소 (도메인 뒤 "/"까지 일치해야 우리 것)
    String domainPrefix = stripTrailingSlash(ftpDomain) + "/";
    if (!fileUrl.startsWith(domainPrefix)) {
      log.info("[member withdrawal] file skipped : not our storage, memberId={}", withdrawnMemberId);
      return;
    }
    String ftpFilePath = fileUrl.substring(domainPrefix.length());
    String directoryPrefix = stripTrailingSlash(ftpDirectory).replaceFirst("^/", "") + "/";
    if (isDeletable(ftpFilePath, directoryPrefix, withdrawnMemberId)) {
      ftpDeleteChannel.send(MessageBuilder.withPayload(ftpFilePath).setHeader("file_name", ftpFilePath).build());
    }
  }

  private boolean isDeletable(String filePath, String directoryPrefix, UUID withdrawnMemberId) {
    if (!filePath.startsWith(directoryPrefix)) {
      return false;
    }
    String fileName = filePath.substring(directoryPrefix.length());
    if (!SAFE_FILE_NAME_PATTERN.matcher(fileName).matches() || fileName.equals(".") || fileName.equals("..")) {
      return false;
    }
    return !isReferenced(fileName, withdrawnMemberId);
  }

  // 참조 6곳 (물품 사진, 프로필, 홈 팝업, 공지, 푸시 캠페인, 다른 회원 채팅), 파일명 기준
  private boolean isReferenced(String fileName, UUID withdrawnMemberId) {
    String fileNameSuffix = "/" + fileName;
    return itemImageRepository.existsByImageUrlEndingWith(fileNameSuffix)
        || memberRepository.existsByProfileUrlEndingWith(fileNameSuffix)
        || homePopupRepository.existsByImageUrlEndingWith(fileNameSuffix)
        || announcementRepository.existsByImageUrlEndingWith(fileNameSuffix)
        || pushCampaignRepository.existsByImageUrlEndingWith(fileNameSuffix)
        || mongoTemplate.exists(Query.query(Criteria.where("senderId").ne(withdrawnMemberId)
            .and("imageUrls").regex(Pattern.quote(fileNameSuffix) + "$")), ChatMessage.class);
  }

  private String stripTrailingSlash(String path) {
    return path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
  }
}
