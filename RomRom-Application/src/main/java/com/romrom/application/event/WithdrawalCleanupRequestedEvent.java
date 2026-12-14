package com.romrom.application.event;

import java.util.UUID;

/**
 * 탈퇴 정리 작업 저장 > 커밋 후 즉시 1회 실행
 */
public record WithdrawalCleanupRequestedEvent(UUID cleanupTaskId) {
}
