package com.demo.auth.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.demo.auth.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserMapper extends BaseMapper<User> {
    
    @Select("SELECT * FROM sys_user WHERE username = #{username}")
    User selectByUsername(@Param("username") String username);
    
    @Select("SELECT * FROM sys_user WHERE email = #{email}")
    User selectByEmail(@Param("email") String email);
    
    @Select("SELECT COUNT(*) FROM sys_user WHERE username = #{username}")
    int existsByUsername(@Param("username") String username);
}