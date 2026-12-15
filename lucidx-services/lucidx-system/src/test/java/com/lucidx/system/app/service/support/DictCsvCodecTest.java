package com.lucidx.system.app.service.support;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DictCsvCodecTest {

    @Test
    void parseShouldHandleBomQuotesCommaAndNewline() {
        String csv = "\uFEFFtypeCode,label,value,sortNo,status,remark\r\n"
                + "order_status,\"待支付, 已下单\",PENDING,1,ACTIVE,\"第一行\r\n第二行\"\r\n";
        List<String[]> rows = DictCsvCodec.parse(csv.getBytes(StandardCharsets.UTF_8));

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)[1]).isEqualTo("待支付, 已下单");
        assertThat(rows.get(0)[5]).isEqualTo("第一行\r\n第二行");
    }

    @Test
    void renderShouldRoundTripAndStartWithBom() {
        List<String[]> rows = List.<String[]>of(new String[]{"order_status", "待支付", "PENDING", "1", "ACTIVE", "包含,逗号"});
        byte[] rendered = DictCsvCodec.render(rows);

        assertThat(rendered[0]).isEqualTo((byte) 0xEF);
        assertThat(rendered[1]).isEqualTo((byte) 0xBB);
        assertThat(rendered[2]).isEqualTo((byte) 0xBF);
        assertThat(DictCsvCodec.parse(rendered).get(0)[5]).isEqualTo("包含,逗号");
    }

    @Test
    void invalidHeaderShouldBeRejected() {
        String csv = "type,label,value,sortNo,status,remark\n";
        assertThatThrownBy(() -> DictCsvCodec.parse(csv.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(ServiceException.class)
                .extracting(error -> ((ServiceException) error).getCode())
                .isEqualTo(ErrorCode.PARAM_INVALID.getCode());
    }
}
