package com.romrom.common.event;

import java.util.UUID;

/**
 * 탈퇴 회원이 참여한 채팅방에서 남은 회원까지 나감 > 탈퇴 회원 메시지 파기 대상
 */
public record WithdrawnMemberRoomAbandonedEvent(UUID withdrawnMemberId) {
}
