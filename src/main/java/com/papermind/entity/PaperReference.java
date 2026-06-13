package com.papermind.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("paper_reference")
public class PaperReference {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long paperId;

    private Integer referenceNumber;

    private String rawText;

    private String title;

    private String authors;

    private Integer publicationYear;

    private String venue;

    private String doi;

    private String url;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
