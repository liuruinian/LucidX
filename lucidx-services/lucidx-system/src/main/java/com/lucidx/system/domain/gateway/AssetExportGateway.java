package com.lucidx.system.domain.gateway;
import java.util.List;

import com.lucidx.system.domain.model.entity.Asset;

public interface AssetExportGateway {
    List<Long> listedAfter(long after, int limit);

    List<Asset> exportable(List<Long> listedIds);
}
