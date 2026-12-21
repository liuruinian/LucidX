package com.lucidx.report.infrastructure.mapper;
import java.time.LocalDate;
import java.util.List;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.lucidx.common.permission.DataScope;
import com.lucidx.report.ReportFields;
import com.lucidx.report.domain.Ledger;
import com.lucidx.report.domain.LedgerLine;

public interface ReportMapper {
    String SELECTED = """
        <script>
          select reference, category, booked_on, amount, email from lx_report_entry
          where id in
          <foreach collection="ids" item="id" open="(" separator="," close=")">
            #{id}
          </foreach>
          order by booked_on, id
        </script>
        """;

    @DataScope("system:report:design")
    @Insert("""
        insert into lx_report_design (id, title, layout, created_by, updated_by)
        values (#{id}, #{title}, #{layout}, #{actor}, #{actor})
        """)
    int publish(
        @Param("id") long id,
        @Param("title") String title,
        @Param("layout") String layout,
        @Param("actor") String actor
    );

    @DataScope(ReportFields.LIST)
    @Select("select id, title from lx_report_design order by id desc limit 100")
    List<Ledger.Summary> designs();

    @DataScope(ReportFields.LIST)
    @Select("select layout from lx_report_design where id = #{id}")
    String layout(@Param("id") long id);

    @DataScope(ReportFields.EXPORT)
    @Select("select count(*) from lx_report_design where id = #{id}")
    int exportable(@Param("id") long id);

    @DataScope(ReportFields.RECORD)
    @Insert("""
        insert into lx_report_entry (id, reference, category, booked_on, amount, email, created_by, updated_by)
        values (#{id}, #{line.reference}, #{line.category}, #{line.bookedOn}, #{line.amount}, #{line.email}, #{actor}, #{actor})
        """)
    int record(@Param("id") long id, @Param("line") LedgerLine line, @Param("actor") String actor);

    @DataScope(ReportFields.LIST)
    @Select("""
        <script>
          select id from lx_report_entry
          <where>
            <if test="from != null"> and booked_on &gt;= #{from}</if>
            <if test="to != null"> and booked_on &lt;= #{to}</if>
          </where>
          order by booked_on, id limit 501
        </script>
        """)
    List<Long> candidates(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @DataScope(ReportFields.LIST)
    @Select(SELECTED)
    List<LedgerLine> preview(@Param("ids") List<Long> ids);

    @DataScope(ReportFields.EXPORT)
    @Select(SELECTED)
    List<LedgerLine> export(@Param("ids") List<Long> ids);
}
