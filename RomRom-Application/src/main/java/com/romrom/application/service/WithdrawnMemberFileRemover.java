package com.romrom.application.service;

import com.romrom.storage.service.StorageService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 탈퇴 회원 파일 삭제: 참조가 없는 파일만 삭제 (판단은 StorageService 한 곳), 업로드 기록 정리
 * 실패는 예외로 전달 (정리 작업 재시도 대상) (#881)
 */
@Component
@RequiredArgsConstructor
public class WithdrawnMemberFileRemover {

  private final StorageService storageService;

  public void delete(String fileUrl, UUID withdrawnMemberId) {
    storageService.deleteUnreferencedImages(List.of(fileUrl), withdrawnMemberId);
  }

  // 남은 파일이 있어도 회원 식별자와의 연결은 제거
  public void forgetUploadRecords(UUID withdrawnMemberId) {
    storageService.forgetUploadsOf(withdrawnMemberId);
  }
}
