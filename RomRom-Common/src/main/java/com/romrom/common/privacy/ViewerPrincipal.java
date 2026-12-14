package com.romrom.common.privacy;

/**
 * 로그인한 요청자 (응답에서 본인 여부 판단)
 */
public interface ViewerPrincipal {

  String getMemberId();
}
