package com.romrom.storage.constant;

import static com.romrom.storage.constant.UploadType.IMAGE;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum MimeType {

  // 이미지 MIME 타입
  JPEG("image/jpeg", IMAGE),
  JPG("image/jpeg", IMAGE),
  PNG("image/png", IMAGE),
  GIF("image/gif", IMAGE),
  BMP("image/bmp", IMAGE),
  TIFF("image/tiff", IMAGE),
  SVG("image/svg+xml", IMAGE),
  WEBP("image/webp", IMAGE);


  private final String mimeType;
  private final UploadType uploadType;

  // 이미지 MIME 타입 집합 (정적 캐싱 - 호출마다 Set 재생성 방지)
  private static final Set<String> IMAGE_MIME_TYPES = Collections.unmodifiableSet(
      Arrays.stream(MimeType.values())
          .filter(type -> type.getUploadType().equals(IMAGE))
          .map(MimeType::getMimeType)
          .collect(Collectors.toSet())
  );

  private static final Map<String, String> EXTENSION_TO_MIME_TYPE = Map.of(
      "jpg", "image/jpeg",
      "jpeg", "image/jpeg",
      "png", "image/png",
      "gif", "image/gif",
      "bmp", "image/bmp",
      "tiff", "image/tiff",
      "tif", "image/tiff",
      "svg", "image/svg+xml",
      "webp", "image/webp"
  );

  // 이미지 MIME 타입 유효성 검증
  public static boolean isValidImageMimeType(String mimeType) {
    return IMAGE_MIME_TYPES.contains(mimeType.toLowerCase());
  }

  /**
   * 파일 앞부분(매직 바이트) > 이미지 MIME 타입, 해당 없으면 null (요청 헤더는 위조 가능, SVG는 스크립트 포함 가능해 제외)
   */
  public static String detectImageMimeType(byte[] header) {
    if (startsWith(header, 0, 0xFF, 0xD8, 0xFF)) {
      return JPEG.mimeType;
    }
    if (startsWith(header, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
      return PNG.mimeType;
    }
    if (startsWith(header, 0, 'G', 'I', 'F', '8')) {
      return GIF.mimeType;
    }
    if (startsWith(header, 0, 'B', 'M')) {
      return BMP.mimeType;
    }
    if (startsWith(header, 0, 'I', 'I', 0x2A, 0x00) || startsWith(header, 0, 'M', 'M', 0x00, 0x2A)) {
      return TIFF.mimeType;
    }
    if (startsWith(header, 0, 'R', 'I', 'F', 'F') && startsWith(header, 8, 'W', 'E', 'B', 'P')) {
      return WEBP.mimeType;
    }
    return null;
  }

  private static boolean startsWith(byte[] header, int offset, int... signature) {
    if (header.length < offset + signature.length) {
      return false;
    }
    for (int index = 0; index < signature.length; index++) {
      if (header[offset + index] != (byte) signature[index]) {
        return false;
      }
    }
    return true;
  }

  // application/octet-stream 수신 시 파일명 확장자로 MIME 타입 추론
  public static String inferMimeTypeFromFilename(String filename) {
    if (filename == null || !filename.contains(".")) {
      return null;
    }
    String fileExtension = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase();
    return EXTENSION_TO_MIME_TYPE.get(fileExtension);
  }
}
