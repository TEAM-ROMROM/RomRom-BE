package com.romrom.common.exception;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum ErrorCode {

  // GLOBAL

  MAINTENANCE_MODE(HttpStatus.SERVICE_UNAVAILABLE, "서버 점검 중입니다. 잠시 후 다시 시도해주세요."),

  TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "요청이 너무 많습니다. 잠시 후 다시 시도해주세요."),

  INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버에 문제가 발생했습니다."),

  INVALID_REQUEST(HttpStatus.BAD_REQUEST, "잘못된 요청입니다."),

  API_NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 API를 찾을 수 없습니다."),

  METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식입니다."),

  ACCESS_DENIED(HttpStatus.FORBIDDEN, "접근이 거부되었습니다."),

  // AUTH

  UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "인증에 실패했습니다."),
  
  INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "아이디 또는 비밀번호가 올바르지 않습니다."),

  MISSING_AUTH_TOKEN(HttpStatus.UNAUTHORIZED, "인증 토큰이 필요합니다."),

  INVALID_ACCESS_TOKEN(HttpStatus.UNAUTHORIZED, "유효하지 않은 엑세스 토큰입니다."),

  INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "유효하지 않은 리프레시 토큰입니다."),

  EXPIRED_ACCESS_TOKEN(HttpStatus.UNAUTHORIZED, "엑세스 토큰이 만료되었습니다."),

  EXPIRED_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "리프레시 토큰이 만료되었습니다."),

  REFRESH_TOKEN_NOT_FOUND(HttpStatus.NOT_FOUND, "리프레시 토큰을 찾을 수 없습니다."),

  TOKEN_BLACKLISTED(HttpStatus.UNAUTHORIZED, "블랙리스트처리된 토큰이 요청되었습나다."),

  // OAUTH

  EMPTY_SOCIAL_AUTH_TOKEN(HttpStatus.BAD_REQUEST, "소셜 로그인 인증 토큰이 제공되지 않았습니다."),

  INVALID_SOCIAL_PLATFORM(HttpStatus.BAD_REQUEST, "유효하지 않은 소셜 플랫폼입니다."),

  SOCIAL_API_ERROR(HttpStatus.BAD_GATEWAY, "소셜 로그인 API 호출에 실패하였습니다."),

  KAKAO_API_ERROR(HttpStatus.BAD_GATEWAY, "카카오 사용자 정보 조회에 실패하였습니다."),

  INVALID_SOCIAL_MEMBER_INFO(HttpStatus.BAD_REQUEST, "소셜 로그인 회원 정보가 올바르지 않습니다."),

  // FIREBASE

  INVALID_FIREBASE_TOKEN(HttpStatus.UNAUTHORIZED, "Firebase 인증 토큰이 유효하지 않습니다."),

  EXPIRED_FIREBASE_TOKEN(HttpStatus.UNAUTHORIZED, "Firebase 인증 토큰이 만료되었습니다."),

  FIREBASE_CUSTOM_TOKEN_ISSUE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "Firebase Custom Token 발급에 실패하였습니다."),

  // MEMBER

  MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다."),

  EMAIL_ALREADY_EXISTS(HttpStatus.BAD_REQUEST, "이미 가입된 이메일입니다."),

  EMAIL_ALREADY_REGISTERED(HttpStatus.CONFLICT, "이미 다른 소셜 플랫폼으로 가입된 이메일입니다."),

  DUPLICATE_NICKNAME(HttpStatus.BAD_REQUEST, "이미 사용 중인 닉네임입니다."),

  INVALID_REQUIRED_TERMS_AGREED(HttpStatus.BAD_REQUEST, "필수 이용약관에 동의하지 않았습니다."),

  DELETED_MEMBER(HttpStatus.FORBIDDEN, "탈퇴한 회원입니다."),

  SUSPENDED_MEMBER(HttpStatus.FORBIDDEN, "정지된 회원입니다."),

  // MEMBER BLOCK

  ALREADY_BLOCKED(HttpStatus.BAD_REQUEST, "이미 차단한 회원입니다."),

  CANNOT_BLOCK_SELF(HttpStatus.BAD_REQUEST, "자기 자신을 차단할 수 없습니다."),

  BLOCKED_MEMBER_INTERACTION(HttpStatus.FORBIDDEN, "차단된 회원입니다."),

  // MEMBER LOCATION

  MEMBER_LOCATION_NOT_FOUND(HttpStatus.NOT_FOUND, "회원 위치 정보가 등록되지 않았습니다."),

  // MEMBER LOCATION VERIFICATION (#858, 거부는 system_config location.verification.enforced=true 일 때만)
  LOCATION_NOT_VERIFIED(HttpStatus.FORBIDDEN, "동네 인증이 필요합니다."),
  INVALID_LOCATION_VERIFICATION(HttpStatus.BAD_REQUEST, "동네 인증 방식과 위치가 맞지 않습니다."),

  // FILE

  INVALID_FILE_REQUEST(HttpStatus.BAD_REQUEST, "잘못된 파일이 요청되었습니다."),

  FILE_UPLOAD_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "파일 업로드 중 오류가 발생했습니다."),

  FILE_DELETE_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "파일 삭제 중 오류가 발생했습니다."),

  // REPORT

  REPORT_NOT_FOUND(HttpStatus.NOT_FOUND, "해당 신고를 찾을 수 없습니다."),

  DUPLICATE_REPORT(HttpStatus.FORBIDDEN, "같은 물품을 여러 번 신고할 수 없습니다."),

  TOO_LONG_EXTRA_COMMENT(HttpStatus.BAD_REQUEST, "기타 의견을 글자 수 제한을 넘겨서 작성할 수 없습니다."),

  NULL_EXTRA_COMMENT(HttpStatus.BAD_REQUEST, "기타 의견을 빈 값으로 요청할 수 없습니다."),

  DUPLICATE_MEMBER_REPORT(HttpStatus.FORBIDDEN, "같은 회원을 여러 번 신고할 수 없습니다."),

  SELF_REPORT(HttpStatus.BAD_REQUEST, "자기 자신을 신고할 수 없습니다."),

  // REPORT: 채팅 메시지 신고 (#860)

  DUPLICATE_CHAT_MESSAGE_REPORT(HttpStatus.FORBIDDEN, "같은 메시지를 여러 번 신고할 수 없습니다."),

  // ITEM

  ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "해당 물품을 찾을 수 없습니다."),

  INVALID_ITEM_OWNER(HttpStatus.FORBIDDEN, "해당 물품의 소유자가 아닙니다."),

  ITEM_VALUE_PREDICTION_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "아이템 가격 예측에 실패하였습니다."),

  DELETED_ITEM(HttpStatus.FORBIDDEN, "삭제된 물품입니다."),

  ALREADY_HIDDEN_ITEM(HttpStatus.BAD_REQUEST, "이미 숨긴 물품입니다."),

  HIDDEN_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "숨긴 물품을 찾을 수 없습니다."),

  ITEM_ADMIN_HIDDEN(HttpStatus.FORBIDDEN, "관리자에 의해 노출이 차단된 물품입니다."),

  // ITEM PROMOTION (롬업 우선 노출, #819)

  ITEM_NOT_PROMOTABLE(HttpStatus.BAD_REQUEST, "교환 가능한 물품만 우선 노출할 수 있습니다."),

  ITEM_PROMOTION_ALREADY_ACTIVE(HttpStatus.CONFLICT, "이미 우선 노출 중인 물품입니다. 24시간 후 다시 시도해주세요."),

  ITEM_PROMOTION_DAILY_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "오늘 우선 노출 가능 횟수를 모두 사용했습니다."),

  // ITEM CUSTOM TAG

  TOO_MANY_CUSTOM_TAGS(HttpStatus.BAD_REQUEST, "커스텀 태그의 최대 개수를 초과하였습니다."),

  TOO_LONG_CUSTOM_TAGS(HttpStatus.BAD_REQUEST, "커스텀 태그의 최대 길이를 초과하였습니다."),

  // TRADE

  ALREADY_REQUESTED_ITEM(HttpStatus.BAD_REQUEST, "이미 요청을 보낸 물품입니다."),

  TRADE_REQUEST_NOT_FOUND(HttpStatus.NOT_FOUND, "거래 요청이 존재하지 않습니다."),

  TRADE_ALREADY_PROCESSED(HttpStatus.BAD_REQUEST, "거래 요청이 처리된 물품입니다."),

  TRADE_TO_SELF_FORBIDDEN(HttpStatus.FORBIDDEN, "자신의 물품에 거래 요청을 보낼 수 없습니다."),

  TRADE_ACCESS_FORBIDDEN(HttpStatus.FORBIDDEN, "거래 요청 권한이 없습니다."),

  CANNOT_UPDATE_TRADE_REQUEST(HttpStatus.FORBIDDEN, "거래 요청을 수정할 수 없습니다."),

  TRADE_COMPLETION_REQUEST_NOT_ALLOWED(HttpStatus.FORBIDDEN, "현재 상태에서는 교환 완료 요청을 보낼 수 없습니다."),

  TRADE_COMPLETION_REQUEST_NOT_FOUND(HttpStatus.NOT_FOUND, "진행 중인 교환 완료 요청을 찾을 수 없습니다."),

  TRADE_ALREADY_COMPLETED(HttpStatus.CONFLICT, "이미 완료된 거래입니다."),

  TRADE_COMPLETION_MESSAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "교환 완료 요청 메시지를 찾을 수 없습니다."),

  TRADE_COMPLETION_STATE_MISMATCH(HttpStatus.CONFLICT, "교환 완료 요청 상태와 메시지가 일치하지 않습니다."),

  TRADE_COMPLETION_REQUEST_FORBIDDEN(HttpStatus.FORBIDDEN, "교환 완료 요청 처리 권한이 없습니다."),

  // TRADE REQUEST 추가금·한 줄 메시지 (#859)
  INVALID_TRADE_EXTRA_CHARGE_AMOUNT(HttpStatus.BAD_REQUEST, "추가금은 0원 이상 10,000,000원 이하로 입력해 주세요."),

  INVALID_TRADE_REQUEST_MESSAGE(HttpStatus.BAD_REQUEST, "요청 메시지는 100자 이하의 일반 문자로 입력해 주세요."),

  // TRADE REVIEW

  TRADE_NOT_COMPLETED(HttpStatus.BAD_REQUEST, "거래가 완료되지 않아 후기를 작성할 수 없습니다."),

  TRADE_REVIEW_ALREADY_EXISTS(HttpStatus.BAD_REQUEST, "이미 해당 거래에 후기를 작성했습니다."),

  TRADE_REVIEW_ACCESS_FORBIDDEN(HttpStatus.FORBIDDEN, "해당 거래의 당사자만 후기를 작성할 수 있습니다."),

  TRADE_REVIEW_NOT_FOUND(HttpStatus.NOT_FOUND, "해당 후기가 존재하지 않습니다."),

  // CHAT

  CANNOT_SEND_MESSAGE_TO_DELETED_CHATROOM(HttpStatus.FORBIDDEN, "거래요청이 취소되었거나 거래완료된 상태이므로, 메시지를 보낼 수 없습니다."),

  CANNOT_SEND_MESSAGE_TO_ADMIN_DELETED_ITEM_CHATROOM(HttpStatus.FORBIDDEN, "삭제된 물품이라 더 이상 대화할 수 없습니다."),

  CANNOT_SEND_MESSAGE_TO_CLOSED_CHATROOM(HttpStatus.FORBIDDEN, "종료된 채팅방이라 메시지를 보낼 수 없습니다."),

  CHAT_USER_STATE_NOT_FOUND(HttpStatus.NOT_FOUND, "채팅방 상태를 찾을 수 없습니다."),

  CHATROOM_NOT_FOUND(HttpStatus.NOT_FOUND, "채팅방을 찾을 수 없습니다."),

  CHAT_MESSAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "채팅 메시지를 찾을 수 없습니다."),

  CHATROOM_EXPORT_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "채팅방 추출에 실패했습니다."),

  NOT_CHATROOM_MEMBER(HttpStatus.FORBIDDEN, "채팅방의 멤버만 접근할 수 있는 권한입니다."),

  CANNOT_CREATE_SELF_CHATROOM(HttpStatus.BAD_REQUEST, "자기 자신과는 채팅방을 생성할 수 없습니다."),

  INVALID_SENDER(HttpStatus.FORBIDDEN, "보낸이 정보가 올바르지 않습니다."),

  TRADE_REQUEST_NOT_PENDING(HttpStatus.FORBIDDEN, "거래 요청이 대기 상태가 아닙니다."),

  NOT_TRADE_REQUEST_RECEIVER(HttpStatus.FORBIDDEN, "거래 요청을 받은 사람만이 채팅방을 생성할 수 있습니다."),

  NOT_TRADE_REQUEST_SENDER(HttpStatus.FORBIDDEN, "상대방 회원이 거래 요청의 당사자가 아닙니다."),

  // CHAT: 메시지 삭제·약속 카드 (#860)

  CHAT_MESSAGE_DELETE_NOT_SENDER(HttpStatus.FORBIDDEN, "내가 보낸 메시지만 삭제할 수 있습니다."),

  CHAT_MESSAGE_DELETE_PERIOD_EXPIRED(HttpStatus.BAD_REQUEST, "보낸 지 24시간이 지난 메시지는 삭제할 수 없습니다."),

  CHAT_MESSAGE_NOT_DELETABLE(HttpStatus.BAD_REQUEST, "삭제할 수 없는 메시지입니다."),

  INVALID_CHAT_APPOINTMENT(HttpStatus.BAD_REQUEST, "약속 일시 또는 장소가 올바르지 않습니다."),

  CHAT_APPOINTMENT_ACCEPT_FORBIDDEN(HttpStatus.FORBIDDEN, "약속을 제안받은 사람만 수락할 수 있습니다."),

  CHAT_APPOINTMENT_STATUS_CONFLICT(HttpStatus.CONFLICT, "이미 확정되었거나 취소된 약속입니다."),

  // ITEM LIKES

  SELF_LIKE_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "내 아이템에는 좋아요를 누를 수 없습니다."),

  // Vertex AI Client

  AI_PREDICTED_PRICE_PROMPT_LOAD_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "AI 가격측정 프로포트 로딩에 실패했습니다."),

  VERTEX_REQUEST_SERIALIZATION_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "Vertex AI 요청 JSON 직렬화에 실패했습니다."),

  VERTEX_API_CALL_FAILED(HttpStatus.BAD_GATEWAY, "Vertex AI HTTP 응답에 실패했습니다."),

  VERTEX_RESPONSE_PARSE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "Vertex AI 응답 파싱을 실패하였습니다."),

  VERTEX_AUTH_TOKEN_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "Vertex AI Token을 받아오지 못했습니다."),

  VERTEX_PREDICTIONS_MALFORMED(HttpStatus.BAD_GATEWAY, "Vertex AI 응답의 predictions 형식이 잘못되었습니다."),

  VERTEX_PREDICTIONS_MISSING(HttpStatus.BAD_REQUEST, "Vertex AI 응답에서 predictions 누락 또는 잘못된 형식입니다."),

  // EMBEDDING

  EMBEDDING_NOT_FOUND(HttpStatus.NOT_FOUND, "임베딩을 찾을 수 없습니다."),

  // ADMIN

  UNSUPPORTED_ADMIN_ACTION(HttpStatus.BAD_REQUEST, "지원하지 않는 관리자 액션입니다."),

  ADMIN_ITEM_DELETE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "관리자 물품 삭제에 실패했습니다."),

  ADMIN_DATA_FETCH_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "관리자 데이터 조회에 실패했습니다."),

  // HOME POPUP (#749)
  HOME_POPUP_NOT_FOUND(HttpStatus.NOT_FOUND, "홈 팝업을 찾을 수 없습니다."),
  HOME_POPUP_IMAGE_REQUIRED(HttpStatus.BAD_REQUEST, "홈 팝업 이미지는 필수입니다."),
  INVALID_HOME_POPUP_LINK_URL(HttpStatus.BAD_REQUEST, "홈 팝업 링크는 https:// 또는 romrom:// 로 시작해야 합니다."),
  INVALID_HOME_POPUP_PERIOD(HttpStatus.BAD_REQUEST, "홈 팝업 노출 종료 일시는 시작 일시보다 뒤여야 합니다."),

  // NOTIFICATION
  NOTIFICATION_HISTORY_NOT_FOUND(HttpStatus.NOT_FOUND, "알림 히스토리를 찾을 수 없습니다"),
  INVALID_NOTIFICATION_HISTORY_OWNER(HttpStatus.BAD_REQUEST, "해당 알림의 수신자가 아닙니다"),
  // 공지 상세 (#861)
  ANNOUNCEMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "공지사항을 찾을 수 없습니다."),

  // JSON
  CONVERT_JSON_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "JSON 변환에 실패했습니다"),

  // MINIO
  MINIO_BUCKET_NOT_FOUND(HttpStatus.NOT_FOUND, "MinIO 버킷을 찾을 수 없습니다."),
  MINIO_BUCKET_CREATE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "MinIO 버킷 생성에 실패했습니다."),
  MINIO_BUCKET_DELETE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "MinIO 버킷 삭제에 실패했습니다."),
  MINIO_BUCKET_LIST_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "MinIO 버킷 목록 조회에 실패했습니다."),
  MINIO_FILE_UPLOAD_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "MinIO 파일 업로드에 실패했습니다."),
  MINIO_FILE_DOWNLOAD_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "MinIO 파일 다운로드에 실패했습니다."),
  MINIO_FILE_DELETE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "MinIO 파일 삭제에 실패했습니다."),
  MINIO_FILE_INFO_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "MinIO 파일 정보 조회에 실패했습니다."),
  MINIO_OBJECT_LIST_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "MinIO 오브젝트 목록 조회에 실패했습니다."),
  MINIO_PRESIGNED_URL_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "MinIO Presigned URL 생성에 실패했습니다."),
  MINIO_INVALID_BUCKET_NAME(HttpStatus.BAD_REQUEST, "유효하지 않은 MinIO 버킷 이름입니다."),
  MINIO_INVALID_OBJECT_NAME(HttpStatus.BAD_REQUEST, "유효하지 않은 MinIO 오브젝트 이름입니다."),

  // SECURED API
  MISSING_SIGNATURE_HEADER(HttpStatus.UNAUTHORIZED, "서명 헤더가 누락되었습니다."),
  EXPIRED_SIGNATURE_TIMESTAMP(HttpStatus.UNAUTHORIZED, "요청 타임스탬프가 만료되었습니다."),
  INVALID_SIGNATURE(HttpStatus.UNAUTHORIZED, "유효하지 않은 서명입니다."),

  // 서버 대행 외부 API (#933)
  APPLE_TOKEN_REVOKE_FAILED(HttpStatus.BAD_GATEWAY, "Apple 계정 연결 해제에 실패했습니다."),
  NAVER_MAP_API_ERROR(HttpStatus.BAD_GATEWAY, "지도 정보를 가져오지 못했습니다."),

  // UGC
  PROHIBITED_CONTENT(HttpStatus.BAD_REQUEST, "부적절한 표현이 포함되어 있습니다."),

  // ADMIN MEMBER 360
  MEMBER_ALREADY_DELETED(HttpStatus.CONFLICT, "이미 탈퇴 처리된 회원입니다."),
  ADMIN_SELF_ACTION_FORBIDDEN(HttpStatus.FORBIDDEN, "관리자 본인 계정에 대한 작업은 허용되지 않습니다."),
  ADMIN_TARGET_FORBIDDEN(HttpStatus.FORBIDDEN, "다른 관리자 계정에 대한 작업은 허용되지 않습니다."),

  // 관리자 계정 (#838, 401이면 관리자 화면이 로그인으로 이동하므로 400 사용)
  ADMIN_CURRENT_PASSWORD_MISMATCH(HttpStatus.BAD_REQUEST, "현재 비밀번호가 올바르지 않습니다."),

  ADMIN_NEW_PASSWORD_INVALID(HttpStatus.BAD_REQUEST, "새 비밀번호는 8자 이상이고 현재 비밀번호와 달라야 합니다."),

  // 검색·희망 카테고리·탈퇴 사유·닉네임 규칙 (#862)
  INVALID_SEARCH_KEYWORD(HttpStatus.BAD_REQUEST, "검색어를 1자 이상 입력해 주세요."),
  TOO_MANY_WANTED_ITEM_CATEGORIES(HttpStatus.BAD_REQUEST, "희망 교환 카테고리는 최대 3개까지 고를 수 있어요."),
  TOO_LONG_WITHDRAWAL_REASON_DETAIL(HttpStatus.BAD_REQUEST, "탈퇴 사유는 500자까지 입력할 수 있어요."),
  INVALID_NICKNAME_LENGTH(HttpStatus.BAD_REQUEST, "닉네임은 2자 이상 20자 이하로 입력해 주세요."),
  INVALID_NICKNAME_CHARACTER(HttpStatus.BAD_REQUEST, "닉네임은 한글, 영문, 숫자, 밑줄(_)만 사용할 수 있어요."),
  RESERVED_NICKNAME(HttpStatus.BAD_REQUEST, "사용할 수 없는 닉네임이에요."),

  // 키워드 알림 (#873, 메시지는 앱에 그대로 표시)
  INVALID_KEYWORD_ALERT_LENGTH(HttpStatus.BAD_REQUEST, "키워드는 2자 이상 20자 이하로 입력해 주세요."),
  KEYWORD_ALERT_LIMIT_EXCEEDED(HttpStatus.BAD_REQUEST, "키워드는 최대 10개까지 등록할 수 있어요."),
  DUPLICATE_KEYWORD_ALERT(HttpStatus.BAD_REQUEST, "이미 등록한 키워드예요."),
  KEYWORD_ALERT_NOT_FOUND(HttpStatus.NOT_FOUND, "등록된 키워드를 찾을 수 없어요."),

  // 공지 링크 (#873)
  INVALID_ANNOUNCEMENT_LINK_URL(HttpStatus.BAD_REQUEST, "공지 링크는 https:// 또는 romrom:// 로 시작해야 합니다."),

  // 푸시 캠페인 (#874)
  PUSH_CAMPAIGN_NOT_FOUND(HttpStatus.NOT_FOUND, "푸시 캠페인을 찾을 수 없습니다."),
  INVALID_PUSH_CAMPAIGN_CONTENT(HttpStatus.BAD_REQUEST, "푸시 제목(최대 100자)과 본문(최대 1000자)을 확인해 주세요."),
  INVALID_PUSH_DEEP_LINK(HttpStatus.BAD_REQUEST, "푸시 이동 링크는 romrom:// 또는 https:// 로 시작해야 합니다."),
  INVALID_PUSH_IMAGE_URL(HttpStatus.BAD_REQUEST, "푸시 이미지 주소는 https:// 로 시작해야 합니다."),
  INVALID_PUSH_CAMPAIGN_TARGET(HttpStatus.BAD_REQUEST, "푸시 발송 대상 조건을 확인해 주세요."),
  INVALID_PUSH_CAMPAIGN_SCHEDULE(HttpStatus.BAD_REQUEST, "예약 시각은 현재보다 뒤여야 합니다."),
  ADVERTISEMENT_PUSH_NIGHT_RESTRICTED(HttpStatus.BAD_REQUEST, "광고성 푸시는 21:00~08:00에 보낼 수 없습니다."),
  PUSH_CAMPAIGN_NOT_CANCELABLE(HttpStatus.BAD_REQUEST, "예약 상태인 캠페인만 취소할 수 있습니다."),
  PUSH_TEST_TOKEN_NOT_FOUND(HttpStatus.BAD_REQUEST, "관리자 계정에 등록된 푸시 토큰이 없습니다."),
  ;

  private final HttpStatus status;
  private final String message;
}
