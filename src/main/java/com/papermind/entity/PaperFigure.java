package com.papermind.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("paper_figure")
public class PaperFigure {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long paperId;

    private Integer pageNumber;

    private String figureNumber;

    private String title;

    private String caption;

    private String objectName;

    private String imageUrl;

    private String imageFormat;

    private Integer width;

    private Integer height;

    private Integer figureOrder;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
