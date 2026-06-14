package com.papermind.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.papermind.entity.PaperChunkEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface PaperChunkMapper extends BaseMapper<PaperChunkEntity> {

    @Select("""
            <script>
            SELECT id, paper_id, section_id, section_title, section_type,
                   start_page, end_page, content, content_clean, token_count,
                   order_index, source_type, created_at
            FROM paper_chunk
            WHERE paper_id = #{paperId}
              AND (
                content_clean LIKE CONCAT('%', #{keyword}, '%')
                OR section_title LIKE CONCAT('%', #{keyword}, '%')
              )
              AND source_type = 'SECTION'
              <if test="includeReferences == false">
                AND section_type NOT IN (
                    'REFERENCE', 'ACKNOWLEDGEMENT', 'FUNDING', 'AUTHOR_CONTRIBUTION'
                )
              </if>
            ORDER BY
              <choose>
                <when test="boostedTypes != null and !boostedTypes.isEmpty()">
                  CASE
                    <foreach collection="boostedTypes" item="type">
                      WHEN section_type = #{type} THEN 0
                    </foreach>
                    ELSE 1
                  END,
                </when>
              </choose>
              CASE WHEN section_title LIKE CONCAT('%', #{keyword}, '%') THEN 0 ELSE 1 END,
              order_index
            LIMIT #{limit}
            </script>
            """)
    List<PaperChunkEntity> searchByKeyword(
            @Param("paperId") Long paperId,
            @Param("keyword") String keyword,
            @Param("includeReferences") boolean includeReferences,
            @Param("boostedTypes") List<String> boostedTypes,
            @Param("limit") int limit
    );

    @Select("""
            <script>
            SELECT id, paper_id, section_id, section_title, section_type,
                   start_page, end_page, content, content_clean, token_count,
                   order_index, source_type, created_at
            FROM paper_chunk
            WHERE paper_id = #{paperId}
              AND source_type = 'SECTION'
              AND section_type IN
              <foreach collection="sectionTypes" item="type"
                       open="(" separator="," close=")">
                #{type}
              </foreach>
            ORDER BY
              CASE
                WHEN LOWER(content_clean) LIKE '%in summary%' THEN 0
                WHEN LOWER(content_clean) LIKE '%we demonstrate%' THEN 0
                WHEN LOWER(content_clean) LIKE '%this work%' THEN 0
                WHEN LOWER(content_clean) LIKE '%first step%' THEN 0
                WHEN LOWER(content_clean) LIKE '%future measurements%' THEN 0
                ELSE 1
              END,
              CASE
                <foreach collection="sectionTypes" item="type" index="index">
                  WHEN section_type = #{type} THEN #{index}
                </foreach>
                ELSE 999
              END,
              order_index
            LIMIT #{limit}
            </script>
            """)
    List<PaperChunkEntity> searchBySectionTypes(
            @Param("paperId") Long paperId,
            @Param("sectionTypes") List<String> sectionTypes,
            @Param("limit") int limit
    );
}
