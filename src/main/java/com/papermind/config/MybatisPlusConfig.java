package com.papermind.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

@Configuration
@MapperScan("com.papermind.mapper")
public class MybatisPlusConfig {
}
