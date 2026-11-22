package com.aidemo.api.bi.mapper;

import com.aidemo.api.bi.entity.BiUserFavorite;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface BiUserFavoriteMapper {
    List<BiUserFavorite> selectByUserId(@Param("userId") Long userId, @Param("targetType") String targetType);
    BiUserFavorite selectOne(@Param("userId") Long userId, @Param("targetType") String targetType, @Param("targetId") Long targetId);
    int insert(BiUserFavorite entity);
    int deleteById(@Param("id") Long id);
}
