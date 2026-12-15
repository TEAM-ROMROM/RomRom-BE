package com.romrom.common.privacy;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.BeanProperty;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.ContextualSerializer;
import java.io.IOException;

/**
 * 본인·관리자에게만 값, 그 외 null (필드는 유지: 출시된 앱 호환)
 */
public class OwnerOnlySerializer extends JsonSerializer<Object> implements ContextualSerializer {

  // 필드 타입·@JsonFormat을 반영한 원래 직렬화기
  private final JsonSerializer<Object> valueSerializer;

  public OwnerOnlySerializer() {
    this(null);
  }

  private OwnerOnlySerializer(JsonSerializer<Object> valueSerializer) {
    this.valueSerializer = valueSerializer;
  }

  @Override
  public JsonSerializer<?> createContextual(SerializerProvider provider, BeanProperty property)
      throws JsonMappingException {
    return new OwnerOnlySerializer(provider.findPrimaryPropertySerializer(property.getType(), property));
  }

  @Override
  public void serialize(Object value, JsonGenerator generator, SerializerProvider provider) throws IOException {
    if (ProfileViewer.canSeePrivateValuesOf(generator.currentValue())) {
      valueSerializer.serialize(value, generator, provider);
      return;
    }
    generator.writeNull();
  }
}
