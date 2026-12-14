package com.romrom.common.constant;

/**
 * 탈퇴 커밋 후 외부 저장소 정리 단계 (선언 순서 = 실행 순서)
 */
public enum WithdrawalCleanupStep {
  CHAT_ROOM_EXIT,
  // 채팅방 나가기 이후 실행 (상대까지 나간 방 판정)
  CHAT_MESSAGE,
  ACCESS_LOG,
  SANCTION_HISTORY,
  AI_USAGE_HISTORY,
  LIKE_HISTORY,
  ACTIVITY_EVENT,
  ONLINE_PRESENCE,
  // 채팅 사진 주소 수집(CHAT_MESSAGE) 이후 완료 가능
  FILE,
  FIREBASE_ACCOUNT
}
