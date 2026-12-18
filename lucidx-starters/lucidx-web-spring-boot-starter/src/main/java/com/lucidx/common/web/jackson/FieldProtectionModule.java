package com.lucidx.common.web.jackson;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import com.lucidx.common.permission.FieldAccess;
import com.lucidx.common.permission.FieldMasker;
import com.lucidx.common.permission.FieldPolicyCarrier;
import com.lucidx.common.permission.SensitiveField;

import java.util.List;

/**
 * 防御性序列化：应用层未投影的受保护 VO 也不会因漏接入而默认泄露原文。
 */
public final class FieldProtectionModule extends SimpleModule {
    private static final long serialVersionUID = 1L;

    public FieldProtectionModule() {
        super("lucidx-field-protection");
        setSerializerModifier(new BeanSerializerModifier() {
            @Override
            public List<BeanPropertyWriter> changeProperties(SerializationConfig config, BeanDescription bean,
                                                             List<BeanPropertyWriter> properties) {
                return properties.stream().map(property -> {
                    SensitiveField annotation = property.getAnnotation(SensitiveField.class);
                    return annotation == null ? property : new ProtectedWriter(property, annotation);
                }).toList();
            }
        });
    }

    private static final class ProtectedWriter extends BeanPropertyWriter {
        private static final long serialVersionUID = 1L;
        private final SensitiveField field;

        private ProtectedWriter(BeanPropertyWriter base, SensitiveField field) {
            super(base);
            this.field = field;
        }

        @Override
        public void serializeAsField(Object bean, JsonGenerator generator, SerializerProvider provider) throws Exception {
            FieldAccess access = bean instanceof FieldPolicyCarrier carrier && carrier.fieldAccess() != null
                ? carrier.fieldAccess().getOrDefault(field.value(), FieldAccess.hidden()) : FieldAccess.hidden();
            if (access == null || access.read() == FieldAccess.Read.HIDDEN) return;
            if (access.read() == FieldAccess.Read.RAW) {
                super.serializeAsField(bean, generator, provider);
                return;
            }
            Object value = FieldMasker.protect(get(bean), access, field.mask());
            if (value == null) return;
            generator.writeFieldName(getName());
            provider.defaultSerializeValue(value, generator);
        }
    }
}
