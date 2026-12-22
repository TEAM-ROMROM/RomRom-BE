package com.romrom.common.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 로그 이메일 마스킹 검증 (#825)
 */
class LogMaskUtilTest {

  @Test
  @DisplayName("문장 속 이메일 전부 마스킹, 이미 마스킹된 값과 이메일 없는 문장은 그대로")
  void 문장_속_이메일을_마스킹한다() {
    assertEquals("{\"email\" : \"ch***@gmail.com\", \"other\" : \"ji***@naver.com\"}",
        LogMaskUtil.maskEmailsInText("{\"email\" : \"chancamera123@gmail.com\", \"other\" : \"jimhayn@naver.com\"}"));
    assertEquals("회원: ch***@gmail.com", LogMaskUtil.maskEmailsInText("회원: ch***@gmail.com"));
    assertEquals("이메일 없음", LogMaskUtil.maskEmailsInText("이메일 없음"));
    assertNull(LogMaskUtil.maskEmailsInText(null));
  }
}
