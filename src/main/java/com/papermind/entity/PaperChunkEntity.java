package com.papermind.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("paper_chunk")
public class PaperChunkEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long paperId;

    private Long sectionId;

    private String sectionTitle;

    private String sectionType;

    private Integer startPage;

    private Integer endPage;

    private String content;

    private String contentClean;

    private Integer tokenCount;

    private Integer orderIndex;

    private String sourceType;

    private LocalDateTime createdAt;
}
