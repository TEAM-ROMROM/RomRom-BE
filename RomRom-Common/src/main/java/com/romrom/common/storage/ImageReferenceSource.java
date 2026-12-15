package com.romrom.common.storage;

import java.util.Set;
import java.util.UUID;

/**
 * 저장소 이미지를 참조하는 도메인별 조회 (파일 삭제 권한 판단용, 이미지 주소를 저장하는 도메인마다 1개 구현)
 */
public interface ImageReferenceSource {

  // 회원 소유가 아닌 참조(공지·팝업 등)의 소유자 표시
  UUID SYSTEM_OWNER_ID = new UUID(0L, 0L);

  /**
   * 주소 끝이 "/파일명"인 이미지를 참조하는 소유자 목록 (없음 > 빈 목록)
   */
  Set<UUID> findOwnerIds(String fileName);
}
