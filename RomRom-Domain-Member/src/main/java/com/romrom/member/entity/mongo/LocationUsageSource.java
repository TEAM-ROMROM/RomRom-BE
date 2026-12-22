package com.romrom.member.entity.mongo;

// 위치정보가 들어온 경로
public enum LocationUsageSource {
  // 동네 인증·저장
  MEMBER_LOCATION,
  // 물품 거래 희망 위치
  ITEM_TRADE_LOCATION,
  // 채팅 위치 메시지
  CHAT_LOCATION_MESSAGE
}
