package com.papermind.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.papermind.entity.PaperPage;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface PaperPageMapper extends BaseMapper<PaperPage> {

    @Select("""
            SELECT COUNT(*)
            FROM paper_page
            WHERE paper_id = #{paperId}
              AND text IS NOT NULL
              AND CHAR_LENGTH(TRIM(text)) > 0
            """)
    long countNonEmptyPages(@Param("paperId") Long paperId);

    @Select("""
            SELECT id, paper_id, page_number, text, created_at
            FROM paper_page
            WHERE paper_id = #{paperId}
              AND text LIKE CONCAT('%', #{keyword}, '%')
            ORDER BY page_number
            LIMIT #{limit}
            """)
    List<PaperPage> searchByKeyword(
            @Param("paperId") Long paperId,
            @Param("keyword") String keyword,
            @Param("limit") int limit
    );
}
