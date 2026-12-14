package com.romrom.application.event;

import java.util.List;
import java.util.UUID;

/**
 * 탈퇴 커밋 후 외부 저장소 정리 대상: 비식별 전에 확보한 식별자, 삭제할 파일 주소
 */
public record MemberWithdrawnEvent(UUID memberId, String email, String firebaseUid, List<String> fileUrls) {
}
