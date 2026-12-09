package com.sky.mapper;

import com.sky.entity.User;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

@Mapper
public interface UserMapper {
    /**
     * 根据openid查询用户
     * @param openid
     * @return
     */
    @Select("select * from user where openid = #{openid}")
    User getByOpenid(String openid);

    /**
     * 新增用户
     * @param user
     */
    void insert(User user);

    @Select("select count(*) from user where create_time < #{begin}")
    int countCreatedBefore(@Param("begin") LocalDateTime begin);

    @MapKey("date")
    Map<LocalDate, DailyUserCount> getDailyNewUserCounts(@Param("begin") LocalDateTime begin,
                                                       @Param("endExclusive") LocalDateTime endExclusive);

    record DailyUserCount(LocalDate date, int userCount) {
    }
}
