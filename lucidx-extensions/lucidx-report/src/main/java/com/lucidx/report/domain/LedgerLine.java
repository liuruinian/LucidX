package com.lucidx.report.domain;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import com.lucidx.common.core.ServiceException;

public record LedgerLine(
    String reference,
    String category,
    LocalDate bookedOn,
    BigDecimal amount,
    String email
) {
    private static final Pattern REFERENCE = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,31}");

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._%+-]*@[A-Za-z0-9.-]+\\.[A-Za-z]{2,63}");

    public LedgerLine {
        if (reference == null || !REFERENCE.matcher(reference).matches() || !ReportLayout.validText(category, 32)) {
            throw ServiceException.paramInvalid("单号或分类不合法");
        }
        if (bookedOn == null || bookedOn.getYear() < 1 || bookedOn.getYear() > 9999) {
            throw ServiceException.paramInvalid("记账日期无效");
        }
        if (amount == null || amount.scale() < 0 || amount.scale() > 2 || amount.precision() - amount.scale() > 12) {
            throw ServiceException.paramInvalid("金额最多 12 位整数和 2 位小数");
        }
        amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        if (email != null && (email.length() > 160 || !EMAIL.matcher(email).matches())) {
            throw ServiceException.paramInvalid("邮箱格式无效");
        }
    }

    public Map<String, Object> cells() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("reference", reference);
        values.put("category", category);
        values.put("bookedOn", bookedOn.toString());
        values.put("amount", amount.toPlainString());
        values.put("email", email);
        return values;
    }
}
