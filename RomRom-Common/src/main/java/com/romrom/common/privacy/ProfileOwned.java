package com.romrom.common.privacy;

import java.util.UUID;

/**
 * 본인 전용 값을 가진 응답 객체 (소유 회원 ID)
 */
public interface ProfileOwned {

  UUID getMemberId();
}
