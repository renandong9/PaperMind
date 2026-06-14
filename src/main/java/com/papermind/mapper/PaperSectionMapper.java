package com.papermind.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.papermind.entity.PaperSection;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface PaperSectionMapper extends BaseMapper<PaperSection> {

    @Select("""
            SELECT id, paper_id, parent_section_id, section_type, title,
                   section_order, level, start_page, end_page, content,
                   created_at, updated_at
            FROM paper_section
            WHERE paper_id = #{paperId}
              AND (
                  title LIKE CONCAT('%', #{keyword}, '%')
                  OR content LIKE CONCAT('%', #{keyword}, '%')
              )
            ORDER BY
                CASE WHEN title LIKE CONCAT('%', #{keyword}, '%') THEN 0 ELSE 1 END,
                section_order
            LIMIT #{limit}
            """)
    List<PaperSection> searchByKeyword(
            @Param("paperId") Long paperId,
            @Param("keyword") String keyword,
            @Param("limit") int limit
    );

    @Select("""
            SELECT id, paper_id, parent_section_id, section_type, title,
                   section_order, level, start_page, end_page, content,
                   created_at, updated_at
            FROM paper_section
            WHERE paper_id = #{paperId}
              AND (
                  title LIKE CONCAT('%', #{sectionKeyword}, '%')
                  OR section_type LIKE CONCAT('%', #{sectionKeyword}, '%')
              )
            ORDER BY section_order
            LIMIT #{limit}
            """)
    List<PaperSection> searchBySectionKeyword(
            @Param("paperId") Long paperId,
            @Param("sectionKeyword") String sectionKeyword,
            @Param("limit") int limit
    );
}
