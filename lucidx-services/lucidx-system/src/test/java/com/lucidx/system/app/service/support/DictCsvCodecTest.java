package com.lucidx.system.app.service.support;

import java.nio.charset.StandardCharsets;
import java.util.List;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import org.junit.jupiter.api.Test;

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
	void rejectsEmptyDataInvalidEncodingAndMalformedQuotes() {
		String header = "typeCode,label,value,sortNo,status,remark\n";
		for (String body : List.of("", "  \r\n", "state,\"名称\"丢失,OPEN,0,,", "state,错\"误,x,1,,")) {
			assertThatThrownBy(() -> DictCsvCodec.parse((header + body).getBytes(StandardCharsets.UTF_8)))
				.isInstanceOf(ServiceException.class);
		}
		byte[] invalid = (header + "state,x,OPEN,0,,").getBytes(StandardCharsets.UTF_8);
		invalid[header.length() + 6] = (byte) 0xff;
		assertThatThrownBy(() -> DictCsvCodec.parse(invalid))
			.isInstanceOf(ServiceException.class).hasMessageContaining("UTF-8");
	}

	@Test
	void downloadedCellsAreTextAndCanBeReimportedWithoutChangingValues() {
		String[] row = {"order_status", "=1+2", "-1", "1", "ACTIVE", "'+说明"};
		byte[] output = DictCsvCodec.render(List.<String[]>of(row));
		assertThat(new String(output, StandardCharsets.UTF_8)).contains("'=1+2", "'-1");
		assertThat(DictCsvCodec.parse(output).getFirst()).containsExactly(row);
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
