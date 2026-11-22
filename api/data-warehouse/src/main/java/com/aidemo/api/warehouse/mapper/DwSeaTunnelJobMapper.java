package com.aidemo.api.warehouse.mapper;

import com.aidemo.api.warehouse.entity.DwSeaTunnelJob;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface DwSeaTunnelJobMapper {
    int insert(DwSeaTunnelJob job);
    int update(DwSeaTunnelJob job);
    DwSeaTunnelJob selectByJobId(@Param("jobId") String jobId);
    List<DwSeaTunnelJob> selectList(@Param("offset") int offset, @Param("limit") int limit,
                                    @Param("keyword") String keyword, @Param("status") String status);
    int countList(@Param("keyword") String keyword, @Param("status") String status);
    int updateStatus(@Param("jobId") String jobId, @Param("status") String status);
}
