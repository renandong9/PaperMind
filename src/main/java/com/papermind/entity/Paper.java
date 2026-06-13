package com.papermind.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("paper")
public class Paper {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String fileName;

    private String originalFileName;

    private String fileMd5;

    private String fileUrl;

    private String title;

    private String abstractText;

    private String authors;

    private String keywords;

    private Integer pageCount;

    private String parserType;

    private Boolean isScanned;

    private Long textLength;

    private BigDecimal textDensity;

    private String parseMessage;

    private String parseStatus;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
