package com.romrom.storage.service;

import com.romrom.common.exception.CustomException;
import com.romrom.common.exception.ErrorCode;
import com.romrom.storage.dto.CompressedImage;
import com.romrom.storage.dto.StorageRequest;
import com.romrom.storage.dto.StorageResponse;
import com.romrom.storage.util.FileUtil;
import com.romrom.storage.util.MinioUtil;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
@Slf4j
public class StorageService {

  private final MinIoFileServiceImpl minioService;
  private final FtpFileServiceImpl ftpService;
  private final ImageCompressionService imageCompressionService;
  private final ThreadPoolTaskExecutor imageUploadExecutor;
  private final ImageUploadOwnerStore imageUploadOwnerStore;
  private final ImageDeletionGuard imageDeletionGuard;

  public StorageService(
      MinIoFileServiceImpl minioService,
      FtpFileServiceImpl ftpService,
      ImageCompressionService imageCompressionService,
      @Qualifier("imageUploadExecutor") ThreadPoolTaskExecutor imageUploadExecutor,
      ImageUploadOwnerStore imageUploadOwnerStore,
      ImageDeletionGuard imageDeletionGuard
  ) {
    this.minioService = minioService;
    this.ftpService = ftpService;
    this.imageCompressionService = imageCompressionService;
    this.imageUploadExecutor = imageUploadExecutor;
    this.imageUploadOwnerStore = imageUploadOwnerStore;
    this.imageDeletionGuard = imageDeletionGuard;
  }

  /**
   * 이미지 업로드: 파일별 압축 > MinIO(실패 시 FTP), 입력 순서대로 URL 반환
   * DB 작업 없음 > 트랜잭션 없이 실행 (업로드 동안 DB 커넥션 점유 방지, #825)
   */
  public StorageResponse saveImages(StorageRequest request) {
    List<MultipartFile> itemImageFiles = request.getImages();
    List<String> imageUrls = new ArrayList<>();

    List<CompletableFuture<String>> uploadFutures = new ArrayList<>();
    for (MultipartFile file : itemImageFiles) {
      uploadFutures.add(CompletableFuture.supplyAsync(() -> uploadWithFallback(file), imageUploadExecutor));
    }
    for (CompletableFuture<String> uploadFuture : uploadFutures) {
      imageUrls.add(uploadFuture.join());  // 입력 순서 보장
    }
    log.debug("파일 업로드 요청 완료: fileCount={}", imageUrls.size());

    return StorageResponse.builder()
        .imageUrls(imageUrls)
        .build();
  }

  /**
   * 회원 업로드: 업로드 > 파일별 업로드 회원 기록 (저장 전 삭제의 소유 확인용)
   */
  public StorageResponse saveImages(StorageRequest request, UUID uploaderMemberId) {
    StorageResponse response = saveImages(request);
    response.getImageUrls()
        .forEach(imageUrl -> imageUploadOwnerStore.record(FileUtil.extractFileName(imageUrl), uploaderMemberId));
    return response;
  }

  /**
   * 회원 삭제 요청: 전체 주소 확인 > 하나라도 권한 없으면 전체 거부 > 삭제
   */
  public void deleteImagesOfMember(StorageRequest request, UUID memberId) {
    List<String> imageUrls = request.getImageUrls();
    if (imageUrls == null || imageUrls.isEmpty()) {
      throw new CustomException(ErrorCode.INVALID_FILE_REQUEST);
    }
    List<StoredImage> deletableImages = imageUrls.stream()
        .map(imageUrl -> findStoredImage(imageUrl)
            .filter(image -> imageDeletionGuard.canDeleteOnRequest(image.fileName(), memberId))
            .orElseThrow(() -> {
              log.warn("[image delete] rejected 403 : memberId={}, url={}", memberId, toLogSafeText(imageUrl));
              return new CustomException(ErrorCode.ACCESS_DENIED);
            }))
        .toList();
    deletableImages.forEach(image -> {
      image.delete();
      imageUploadOwnerStore.forget(image.fileName());
    });
    log.info("[image delete] deleted : memberId={}, fileCount={}", memberId, deletableImages.size());
  }

  /**
   * 회원 데이터에서 빠진 이미지 정리: 참조가 남았거나 남의 파일이면 남겨 둠
   */
  public void deleteUnreferencedImages(List<String> imageUrls, UUID memberId) {
    for (String imageUrl : imageUrls) {
      findStoredImage(imageUrl)
          .filter(image -> imageDeletionGuard.canDeleteAfterRemoval(image.fileName(), memberId))
          .ifPresentOrElse(image -> {
                image.delete();
                imageUploadOwnerStore.forget(image.fileName());
              },
              () -> log.warn("[image cleanup] kept : memberId={}, url={}", memberId, toLogSafeText(imageUrl)));
    }
  }

  // 탈퇴 회원의 업로드 기록 제거
  public void forgetUploadsOf(UUID memberId) {
    imageUploadOwnerStore.forgetRecordsOf(memberId);
  }

  /**
   * 소유 확인 없는 삭제: 서버가 만든 주소(관리자 홈 팝업)에만 사용
   */
  public void deleteImages(StorageRequest request) {
    List<String> imageUrls = request.getImageUrls();

    for (String imageUrl : imageUrls) {
      deleteByUrl(imageUrl);
    }
    log.debug("파일 삭제 요청 완료: fileCount={}", imageUrls.size());
  }

  // 우리 저장소(MinIO·FTP)에 올라간 이미지 주소인지 확인
  public boolean isStoredImageUrl(String imageUrl) {
    return findStoredImage(imageUrl).isPresent();
  }

  private Optional<StoredImage> findStoredImage(String imageUrl) {
    if (imageUrl == null) {
      return Optional.empty();
    }
    return StoredImage.parse(minioService, imageUrl, MinioUtil.PUBLIC_IMAGES_PATH)
        .or(() -> StoredImage.parse(ftpService, imageUrl, ftpService.uploadFolder()));
  }

  // 외부 입력 로그 정리 (제어문자 > ?, 200자 제한)
  private String toLogSafeText(String externalText) {
    String cleanedText = String.valueOf(externalText).replaceAll("\\p{Cntrl}", "?");
    return cleanedText.length() > 200 ? cleanedText.substring(0, 200) : cleanedText;
  }

  /**
   * MinIO 1순위 업로드, 실패 시 FTP fallback
   * 압축은 여기서 한 번만 수행
   */
  private String uploadWithFallback(MultipartFile file) {
    FileUtil.validateFile(file);

    // 1. 이미지 압축 (공통)
    CompressedImage compressed = imageCompressionService.compress(file);

    // 2. MinIO 시도
    try {
      if (compressed != null) {
        String filePath = uploadCompressed(minioService, compressed);
        return minioService.buildImageUrl(filePath);
      } else {
        String filePath = uploadOriginal(minioService, file);
        return minioService.buildImageUrl(filePath);
      }
    } catch (Exception e) {
      log.warn("MinIO 업로드 실패, FTP fallback 전환: {}", file.getOriginalFilename(), e);
    }

    // 3. FTP fallback
    try {
      if (compressed != null) {
        String filePath = uploadCompressed(ftpService, compressed);
        return ftpService.buildImageUrl(filePath);
      } else {
        String filePath = uploadOriginal(ftpService, file);
        return ftpService.buildImageUrl(filePath);
      }
    } catch (Exception e) {
      log.error("FTP fallback 업로드도 실패: {}", file.getOriginalFilename(), e);
      throw new CustomException(ErrorCode.FILE_UPLOAD_ERROR);
    }
  }

  /**
   * 압축된 이미지를 FileService 구현체로 업로드
   */
  private String uploadCompressed(FileService service, CompressedImage compressed) {
    String fileName = FileUtil.generateFilenameFromString(compressed.getFileName());
    try (InputStream inputStream = new ByteArrayInputStream(compressed.getData())) {
      return service.uploadFile(fileName, inputStream, compressed.getCompressedSize(),
          compressed.getContentType());
    } catch (Exception e) {
      throw new RuntimeException("압축 이미지 업로드 실패: " + compressed.getFileName(), e);
    }
  }

  /**
   * 원본 파일을 FileService 구현체로 업로드
   */
  private String uploadOriginal(FileService service, MultipartFile file) {
    String fileName = FileUtil.generateFilename(file);
    try (InputStream inputStream = file.getInputStream()) {
      return service.uploadFile(fileName, inputStream, file.getSize(), FileUtil.detectImageMimeType(file));
    } catch (Exception e) {
      throw new RuntimeException("원본 파일 업로드 실패: " + file.getOriginalFilename(), e);
    }
  }

  /**
   * URL 형식으로 MinIO인지 FTP인지 판별하여 삭제
   */
  private void deleteByUrl(String imageUrl) {
    // MinIO URL인지 확인
    String minioPath = minioService.extractFilePath(imageUrl);
    if (minioPath != null) {
      minioService.deleteFile(minioPath);
      return;
    }

    // FTP URL인지 확인
    String ftpPath = ftpService.extractFilePath(imageUrl);
    if (ftpPath != null) {
      ftpService.deleteFile(ftpPath);
      return;
    }

    log.warn("알 수 없는 이미지 URL 형식, 삭제 건너뜀: {}", imageUrl);
  }
}
