package com.aidemo.api.bi.mapper;
import com.aidemo.api.bi.entity.BiUserFavorite;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
/**
 * BiUserFavoriteMapper：MyBatis 数据访问接口。
 */
@Mapper
public interface BiUserFavoriteMapper {
    /**
    * 对按用户ID 执行查询 操作。
     *
    * @param userId 参数。
     */
    List<BiUserFavorite> selectByUserId(@Param("userId") Long userId, @Param("targetType") String targetType);
    /**
    * 对One 执行查询 操作。
     *
    * @param userId 参数。
    * @param targetType 参数。
     */
    BiUserFavorite selectOne(@Param("userId") Long userId, @Param("targetType") String targetType,
            @Param("targetId") Long targetId);
/**
 * 对目标数据 执行插入 操作。
 */
    int insert(BiUserFavorite entity);
/**
 * 对按ID 执行删除 操作。
 */
    int deleteById(@Param("id") Long id);
}
