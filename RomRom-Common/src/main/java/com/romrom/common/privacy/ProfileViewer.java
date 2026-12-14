package com.romrom.common.privacy;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 지금 응답을 보는 사람이 본인 값을 볼 수 있는지 판단 (요청 컨텍스트 없음 > 볼 수 없음: 웹소켓·비동기 직렬화)
 */
final class ProfileViewer {

  private static final String ADMIN_AUTHORITY = "ROLE_ADMIN";

  private ProfileViewer() {
  }

  static boolean canSeePrivateValuesOf(Object responseBean) {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null || !(responseBean instanceof ProfileOwned profileOwned)) {
      return false;
    }
    boolean isAdmin = authentication.getAuthorities().stream()
        .anyMatch(authority -> ADMIN_AUTHORITY.equals(authority.getAuthority()));
    return isAdmin || (authentication.getPrincipal() instanceof ViewerPrincipal viewer
        && profileOwned.getMemberId() != null
        && profileOwned.getMemberId().toString().equals(viewer.getMemberId()));
  }
}
