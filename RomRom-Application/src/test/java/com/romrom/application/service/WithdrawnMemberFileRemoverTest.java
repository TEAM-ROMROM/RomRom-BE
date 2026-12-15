package com.romrom.application.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.romrom.storage.service.StorageService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// 탈퇴 파일 삭제: 참조·업로더 판단은 저장소 서비스 한 곳(deleteUnreferencedImages)에서만
class WithdrawnMemberFileRemoverTest {

  private final StorageService storageService = mock(StorageService.class);
  private final WithdrawnMemberFileRemover fileRemover = new WithdrawnMemberFileRemover(storageService);
  private final UUID memberId = UUID.randomUUID();

  @Test
  void deletesOnlyThroughUnreferencedImagePath() {
    fileRemover.delete("https://s3.example.com/romrom/public/images/a.webp", memberId);

    verify(storageService).deleteUnreferencedImages(List.of("https://s3.example.com/romrom/public/images/a.webp"), memberId);
  }

  @Test
  void propagatesStorageFailureSoTheStepIsRetried() {
    doThrow(new IllegalStateException("storage down")).when(storageService).deleteUnreferencedImages(List.of("u"), memberId);

    assertThatThrownBy(() -> fileRemover.delete("u", memberId)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void forgetsUploadRecordsOfTheMember() {
    fileRemover.forgetUploadRecords(memberId);

    verify(storageService).forgetUploadsOf(memberId);
  }
}
