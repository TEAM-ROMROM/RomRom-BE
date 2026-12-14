package com.romrom.storage.service;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 우리 저장소 주소로 확인된 이미지
 *
 * @param fileService 저장된 저장소
 * @param filePath    deleteFile에 넘기는 경로
 * @param fileName    폴더를 뺀 파일명
 */
record StoredImage(FileService fileService, String filePath, String fileName) {

  // 업로드 파일명 문자: 글자, 숫자, 점, 밑줄, 하이픈 (경로 구분자·인코딩·쿼리 불가)
  private static final Pattern SAFE_FILE_NAME_PATTERN = Pattern.compile("[\\p{L}\\p{M}\\p{N}._-]+");

  // 주소가 "저장 폴더 + 안전한 파일명"과 정확히 일치할 때만
  static Optional<StoredImage> parse(FileService fileService, String imageUrl, String uploadFolder) {
    String filePath = fileService.extractFilePath(imageUrl);
    if (filePath == null || !fileService.buildImageUrl(filePath).equals(imageUrl)
        || !filePath.startsWith(uploadFolder)) {
      return Optional.empty();
    }
    String fileName = filePath.substring(uploadFolder.length());
    boolean isSafeFileName = SAFE_FILE_NAME_PATTERN.matcher(fileName).matches()
        && !fileName.equals(".") && !fileName.equals("..");
    return isSafeFileName ? Optional.of(new StoredImage(fileService, filePath, fileName)) : Optional.empty();
  }

  void delete() {
    fileService.deleteFile(filePath);
  }
}
