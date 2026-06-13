package com.papermind.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("paper_section")
public class PaperSection {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long paperId;

    private Long parentSectionId;

    private String sectionType;

    private String title;

    private Integer sectionOrder;

    private Integer level;

    private Integer startPage;

    private Integer endPage;

    private String content;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
