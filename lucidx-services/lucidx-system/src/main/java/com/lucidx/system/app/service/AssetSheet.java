package com.lucidx.system.app.service;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.validation.Validator;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.FieldGuard;
import com.lucidx.common.io.InvalidRow;
import com.lucidx.common.permission.FieldAccess;
import com.lucidx.common.permission.FieldPolicySnapshot;
import com.lucidx.system.app.dto.AssetSaveCmd;
import com.lucidx.system.domain.model.entity.Asset;
import com.lucidx.system.domain.model.entity.AssetFields;

final class AssetSheet {
    static final List<String> BASIC = List.of("code", "name", "quantity", "enabled");

    static final List<String> WITH_EMAIL = List.of("code", "name", "quantity", "enabled", "email");

    static final String EMAIL_PERMISSION = "system:asset:field:email";

    private AssetSheet() {
    }

    static InputRow parse(int number, Map<String, String> values, Validator validator) throws InvalidRow {
        var command = new AssetSaveCmd();
        command.setCode(values.get("code"));
        command.setName(values.get("name"));
        try {
            command.setQuantity(Integer.valueOf(values.get("quantity")));
        } catch (NumberFormatException error) {
            throw new InvalidRow("数量必须是 32 位整数", error);
        }

        String enabled = values.get("enabled");
        if (!Set.of("true", "false").contains(enabled)) {
            throw new InvalidRow("启用列仅接受 true 或 false");
        }
        command.setEnabled(Boolean.valueOf(enabled));
        if (values.containsKey("email")) {
            String email = values.get("email");
            command.setEmail(email.isEmpty() ? null : email);
        }

        if (!validator.validate(command).isEmpty()) {
            throw new InvalidRow("编号、名称或邮箱未通过格式与长度校验");
        }
        try {
            // 在首条写入前运行与单条新增相同的领域规则，临时主键不参与持久化。
            new Asset(1L, command.getCode(), command.getName(), command.getQuantity(), command.getEnabled(), command.getEmail());
        } catch (ServiceException error) {
            if (error.getCode() != ErrorCode.PARAM_INVALID.getCode()) {
                throw error;
            }
            throw new InvalidRow("编号或资产属性不符合业务规则", error);
        }
        return new InputRow(number, command);
    }

    static FieldPolicySnapshot restrict(FieldPolicySnapshot list, FieldPolicySnapshot export) {
        var listed = list.access(EMAIL_PERMISSION).read();
        var exported = export.access(EMAIL_PERMISSION).read();
        if (listed == FieldAccess.Read.HIDDEN || exported == FieldAccess.Read.RAW) {
            return list;
        }
        return export;
    }

    static List<String> headers(FieldPolicySnapshot policy) {
        return policy.access(EMAIL_PERMISSION).read() == FieldAccess.Read.HIDDEN ? BASIC : WITH_EMAIL;
    }

    static List<String> project(Asset asset, FieldGuard fields, FieldPolicySnapshot policy) {
        var row = new ArrayList<String>();
        row.add(asset.code());
        row.add(asset.name());
        row.add(asset.quantity().toString());
        row.add(asset.enabled().toString());

        var sensitive = new HashMap<String, Object>();
        sensitive.put("email", asset.email());
        var visible = fields.project(sensitive, AssetFields.DEFINITIONS, policy);
        if (visible.containsKey("email")) {
            var email = (String) visible.get("email");
            row.add(email == null ? "" : email);
        }
        return row;
    }

    record InputRow(
        int number,
        AssetSaveCmd command
    ) {
    }
}
