package com.romrom.auth.service;

import com.google.firebase.auth.AuthErrorCode;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 탈퇴 회원의 Firebase 인증 계정 삭제 (앱 삭제 실패·관리자 강제 탈퇴 대비, #881)
 */
@Component
@Slf4j
public class FirebaseAccountRemover {

  /**
   * UID(카카오) 또는 이메일(구글·애플)로 계정 확인 > 삭제 (이미 없음 > 정상)
   */
  public void remove(String firebaseUid, String email) {
    if (firebaseUid == null && email == null) {
      return;
    }
    try {
      FirebaseAuth firebaseAuth = FirebaseAuth.getInstance();
      String targetUid = firebaseUid != null ? firebaseUid : firebaseAuth.getUserByEmail(email).getUid();
      firebaseAuth.deleteUser(targetUid);
    } catch (FirebaseAuthException firebaseException) {
      if (firebaseException.getAuthErrorCode() == AuthErrorCode.USER_NOT_FOUND) {
        return;
      }
      throw new IllegalStateException("Firebase account removal failed: " + firebaseException.getAuthErrorCode(),
          firebaseException);
    }
  }
}
