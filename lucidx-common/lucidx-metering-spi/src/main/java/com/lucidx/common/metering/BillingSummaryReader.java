package com.lucidx.common.metering;

import java.time.YearMonth;
import java.util.Optional;

/** 账单只读查询端口；不得暴露支付、订阅或发票写入能力。 */
public interface BillingSummaryReader {

	Optional<BillingSummary> find(long tenantId, YearMonth period);
}
