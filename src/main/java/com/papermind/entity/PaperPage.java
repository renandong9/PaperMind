package com.papermind.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("paper_page")
public class PaperPage {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long paperId;

    private Integer pageNumber;

    private String text;

    private LocalDateTime createdAt;
}
