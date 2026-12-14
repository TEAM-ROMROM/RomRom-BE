package com.romrom.common.privacy;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import java.io.IOException;

/**
 * 본인·관리자 외에는 좌표를 소수 둘째 자리(약 1km)로 반올림: 앱의 동네 이름 표시는 유지
 */
public class CoarseCoordinateSerializer extends JsonSerializer<Double> {

  private static final double COORDINATE_PRECISION = 100.0;

  @Override
  public void serialize(Double coordinate, JsonGenerator generator, SerializerProvider provider) throws IOException {
    double visibleCoordinate = ProfileViewer.canSeePrivateValuesOf(generator.currentValue())
        ? coordinate
        : Math.round(coordinate * COORDINATE_PRECISION) / COORDINATE_PRECISION;
    generator.writeNumber(visibleCoordinate);
  }
}
