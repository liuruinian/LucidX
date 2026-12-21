package com.lucidx.common.io;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImportBatchTest {
    private static final List<String> HEADERS = List.of("code", "count");

    @Test
    void completesAllValidationButNeverExposesAPartiallyAcceptedBatch() throws IOException {
        var batch = parse("code,count\na,3\nb,zero\na,4\nc\n,4\nd,error");

        assertThat(batch.total()).isEqualTo(6);
        assertThat(batch.rows()).isEmpty();
        assertThat(batch.errors()).extracting(RowError::row).containsExactly(3, 4, 5, 6, 7);
        assertThat(batch.errors().toString()).doesNotContain("zero", "error");
    }

    @Test
    void rejectsUnknownHeadersAndEmptyUploadsAndPreservesOrder() throws IOException {
        assertThat(parse("code,tenant_id\na,1").errors()).extracting(RowError::row).containsExactly(1);
        assertThat(parse("").errors()).isNotEmpty();
        assertThat(parse("code,count").errors()).isNotEmpty();

        var batch = parse("code,count\nb,2\na,1");

        assertThat(batch.errors()).isEmpty();
        assertThat(batch.rows()).containsExactly(2, 1);
        assertThatThrownBy(() -> batch.rows().add(0)).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void handsTheOriginalRowNumberToTheWriterForDatabaseConflicts() throws IOException {
        var input = new ByteArrayInputStream("code,count\na,1\nb,2".getBytes(StandardCharsets.UTF_8));

        var batch = ImportBatch.read(
            SheetFormat.CSV,
            input,
            new SheetLimits(1024, 12, 3, 30),
            List.of(HEADERS),
            "code",
            (number, values) -> number + ":" + values.get("code")
        );

        assertThat(batch.rows()).containsExactly("2:a", "3:b");
    }

    private ImportBatch<Integer> parse(String csv) throws IOException {
        var input = new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8));
        var limits = new SheetLimits(1024, 12, 3, 30);
        return ImportBatch.read(SheetFormat.CSV, input, limits, List.of(HEADERS), "code", (number, values) -> {
            try {
                return Integer.parseInt(values.get("count"));
            } catch (NumberFormatException error) {
                throw new InvalidRow("数量必须是整数", error);
            }
        });
    }
}
