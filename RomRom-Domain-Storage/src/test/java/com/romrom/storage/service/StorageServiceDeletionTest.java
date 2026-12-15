package com.romrom.storage.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.romrom.common.exception.CustomException;
import com.romrom.common.storage.ImageReferenceSource;
import com.romrom.storage.dto.StorageRequest;
import com.romrom.storage.properties.MinioProperties;
import com.romrom.storage.util.MinioUtil;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.messaging.MessageChannel;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.util.ReflectionTestUtils;

// 파일 삭제: 본인 파일이면서 다른 곳에서 참조하지 않는 것만
class StorageServiceDeletionTest {

  private static final UUID CALLER = UUID.randomUUID();
  private static final UUID OTHER = UUID.randomUUID();
  private static final String FILE_NAME = "1700000000000_사진.webp";
  private static final String BASE = "https://s3.example.com/romrom/public/images/";
  private static final String URL = BASE + FILE_NAME;

  private final MinioUtil minioUtil = mock(MinioUtil.class);
  private final MessageChannel ftpDeleteChannel = mock(MessageChannel.class);
  private final ImageUploadOwnerStore uploadOwnerStore = mock(ImageUploadOwnerStore.class);
  private final ImageReferenceSource referenceSource = mock(ImageReferenceSource.class);
  private StorageService storageService;

  @BeforeEach
  void setUp() {
    MinioProperties minioProperties = mock(MinioProperties.class);
    lenient().when(minioProperties.getEndpoint()).thenReturn("https://s3.example.com");
    lenient().when(minioProperties.getBucket()).thenReturn("romrom");
    FtpFileServiceImpl ftpService = new FtpFileServiceImpl(mock(MessageChannel.class), ftpDeleteChannel);
    ReflectionTestUtils.setField(ftpService, "dir", "/volume1/files");
    ReflectionTestUtils.setField(ftpService, "domain", "https://files.example.com");
    storageService = new StorageService(new MinIoFileServiceImpl(minioUtil, minioProperties), ftpService,
        mock(ImageCompressionService.class), mock(ThreadPoolTaskExecutor.class), uploadOwnerStore,
        new ImageDeletionGuard(uploadOwnerStore, List.of(referenceSource)));
    lenient().when(uploadOwnerStore.findUploaderId(any())).thenReturn(Optional.empty());
    lenient().when(referenceSource.findOwnerIds(any())).thenReturn(Set.of());
  }

  // ===== 공격 =====

  @Test
  void otherMembersFileIsRejected() {
    when(referenceSource.findOwnerIds(FILE_NAME)).thenReturn(Set.of(OTHER));
    assertRejected(URL);
  }

  @Test
  void fileAlsoReferencedByOthersIsRejectedEvenIfCallerCopiedTheUrl() {
    when(referenceSource.findOwnerIds(FILE_NAME)).thenReturn(Set.of(CALLER, OTHER));
    assertRejected(URL);
  }

  @Test
  void unsavedUploadOfAnotherMemberIsRejected() {
    when(uploadOwnerStore.findUploaderId(FILE_NAME)).thenReturn(Optional.of(OTHER));
    when(referenceSource.findOwnerIds(FILE_NAME)).thenReturn(Set.of(CALLER));
    assertRejected(URL);
  }

  @Test
  void fileWithNoKnownOwnerIsRejected() {
    assertRejected(URL);
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "https://s3.example.com/other-bucket/public/images/1_a.webp",
      "https://s3.example.com/romrom/private/1_a.webp",
      "https://s3.example.com/romrom/public/images/../private/1_a.webp",
      "https://s3.example.com/romrom/public/images/%2e%2e%2fsecret",
      "https://s3.example.com/romrom/public/images/sub/1_a.webp",
      "https://s3.example.com/romrom/public/images/1_a.webp?versionId=1",
      "https://s3.example.com/romrom/public/images/..",
      "https://s3.example.com/romrom/public/images/",
      "https://evil.example.com/romrom/public/images/1_a.webp",
      "https://files.example.com.evil.com/volume1/files/1_a.webp",
      "https://files.example.com/volume1/files/../../etc/passwd",
      "https://files.example.com/etc/passwd"
  })
  void foreignOrTraversingUrlsAreRejected(String imageUrl) {
    lenient().when(uploadOwnerStore.findUploaderId(any())).thenReturn(Optional.of(CALLER));
    assertRejected(imageUrl);
  }

  @Test
  void oneForbiddenUrlRejectsTheWholeRequest() {
    when(uploadOwnerStore.findUploaderId(FILE_NAME)).thenReturn(Optional.of(CALLER));
    assertRejected(URL, BASE + "1_other.webp");
  }

  @Test
  void itemEditDoesNotDeleteAFileSomeoneStillReferences() {
    when(referenceSource.findOwnerIds(FILE_NAME)).thenReturn(Set.of(OTHER));
    storageService.deleteUnreferencedImages(List.of(URL), CALLER);
    verifyNothingDeleted();
  }

  // ===== 정상 사용 =====

  @Test
  void justUploadedFileCanBeDeletedBeforeSaving() {
    when(uploadOwnerStore.findUploaderId(FILE_NAME)).thenReturn(Optional.of(CALLER));
    storageService.deleteImagesOfMember(request(URL), CALLER);
    verify(minioUtil).deleteFile("romrom", "public/images/" + FILE_NAME);
  }

  @Test
  void ownSavedFileWithoutUploadRecordCanBeDeleted() {
    when(referenceSource.findOwnerIds(FILE_NAME)).thenReturn(Set.of(CALLER));
    storageService.deleteImagesOfMember(request(URL), CALLER);
    verify(minioUtil).deleteFile("romrom", "public/images/" + FILE_NAME);
  }

  @Test
  void ownFtpFallbackFileCanBeDeleted() {
    when(uploadOwnerStore.findUploaderId("1_a.webp")).thenReturn(Optional.of(CALLER));
    when(ftpDeleteChannel.send(any())).thenReturn(true);
    storageService.deleteImagesOfMember(request("https://files.example.com/volume1/files/1_a.webp"), CALLER);
    verify(ftpDeleteChannel).send(any());
  }

  @Test
  void itemEditDeletesTheRemovedFile() {
    storageService.deleteUnreferencedImages(List.of(URL), CALLER);
    verify(minioUtil).deleteFile("romrom", "public/images/" + FILE_NAME);
  }

  @Test
  void deletedFileLeavesNoUploaderRecord() {
    storageService.deleteUnreferencedImages(List.of(URL), CALLER);
    verify(uploadOwnerStore).forget(FILE_NAME);
  }

  @Test
  void keptFileKeepsItsUploaderRecord() {
    when(referenceSource.findOwnerIds(FILE_NAME)).thenReturn(Set.of(OTHER));
    storageService.deleteUnreferencedImages(List.of(URL), CALLER);
    verify(uploadOwnerStore, org.mockito.Mockito.never()).forget(any());
  }

  @Test
  void withdrawalForgetsEveryUploadRecordOfTheMember() {
    storageService.forgetUploadsOf(CALLER);
    verify(uploadOwnerStore).forgetRecordsOf(CALLER);
  }

  @Test
  void uploadRecordsTheUploaderByFileName() {
    StorageService uploadingService = org.mockito.Mockito.spy(storageService);
    org.mockito.Mockito.doReturn(com.romrom.storage.dto.StorageResponse.builder().imageUrls(List.of(URL)).build())
        .when(uploadingService).saveImages(any(StorageRequest.class));

    uploadingService.saveImages(StorageRequest.builder().build(), CALLER);

    verify(uploadOwnerStore).record(FILE_NAME, CALLER);
  }

  private void assertRejected(String... imageUrls) {
    assertThatThrownBy(() -> storageService.deleteImagesOfMember(request(imageUrls), CALLER))
        .isInstanceOf(CustomException.class);
    verifyNothingDeleted();
  }

  private void verifyNothingDeleted() {
    verify(minioUtil, never()).deleteFile(any(), any());
    verify(ftpDeleteChannel, never()).send(any());
  }

  private StorageRequest request(String... imageUrls) {
    return StorageRequest.builder().imageUrls(List.of(imageUrls)).build();
  }
}
