package com.lucidx.common.web.jackson;

import java.util.List;

import com.lucidx.common.permission.FieldAccess;
import com.lucidx.common.permission.FieldMasker;
import com.lucidx.common.permission.FieldPolicyCarrier;
import com.lucidx.common.permission.SensitiveField;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.SerializationConfig;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.BeanPropertyWriter;
import tools.jackson.databind.ser.ValueSerializerModifier;

/**
 * 防御性序列化：应用层未投影的受保护 VO 也不会因漏接入而默认泄露原文。
 */
public final class FieldProtectionModule extends SimpleModule {
	private static final long serialVersionUID = 1L;

	public FieldProtectionModule() {
		super("lucidx-field-protection");
		setSerializerModifier(new ValueSerializerModifier() {
			@Override
			public List<BeanPropertyWriter> changeProperties(
					SerializationConfig config, BeanDescription.Supplier bean,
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
		public void serializeAsProperty(Object bean, JsonGenerator generator, SerializationContext provider)
				throws Exception {
			FieldAccess access = bean instanceof FieldPolicyCarrier carrier && carrier.fieldAccess() != null
				? carrier.fieldAccess().getOrDefault(this.field.value(), FieldAccess.hidden()) : FieldAccess.hidden();
			if (access == null || access.read() == FieldAccess.Read.HIDDEN) {
				return;
			}
			if (access.read() == FieldAccess.Read.RAW) {
				super.serializeAsProperty(bean, generator, provider);
				return;
			}
			Object value = FieldMasker.protect(get(bean), access, this.field.mask());
			if (value == null) {
				return;
			}
			provider.defaultSerializeProperty(getName(), value, generator);
		}
	}
}
