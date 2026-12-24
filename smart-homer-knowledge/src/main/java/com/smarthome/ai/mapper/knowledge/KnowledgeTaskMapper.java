package com.smarthome.ai.mapper.knowledge;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarthome.ai.entity.knowledge.KnowledgeTask;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface KnowledgeTaskMapper extends BaseMapper<KnowledgeTask> {

    @Select("SELECT id FROM knowledge_task "
            + "WHERE status = 'PENDING' AND attempts < max_attempts AND next_retry_at <= NOW(3) "
            + "ORDER BY next_retry_at, id LIMIT #{limit}")
    List<Long> selectPendingIds(@Param("limit") int limit);

    /**
     * 原子领取：只有把 PENDING 改成 PROCESSING 的那一次更新才算领取成功。
     * 多实例并发时，affectedRows 只会有一个实例拿到 1。
     */
    @Update("UPDATE knowledge_task "
            + "SET status = 'PROCESSING', locked_by = #{owner}, "
            + "locked_until = TIMESTAMPADD(SECOND, #{lockSeconds}, NOW(3)), "
            + "attempts = attempts + 1, updated_at = NOW(3) "
            + "WHERE id = #{id} AND status = 'PENDING' AND attempts < max_attempts")
    int claim(@Param("id") Long id,
              @Param("owner") String owner,
              @Param("lockSeconds") int lockSeconds);

    /**
     * 回收进程崩溃后一直卡在 PROCESSING 的任务。
     */
    @Update("UPDATE knowledge_task "
            + "SET status = 'PENDING', locked_by = NULL, locked_until = NULL, updated_at = NOW(3) "
            + "WHERE status = 'PROCESSING' AND locked_until < NOW(3)")
    int releaseExpired();

    @Update("UPDATE knowledge_task "
            + "SET status = 'DONE', locked_by = NULL, locked_until = NULL, "
            + "last_error = NULL, finished_at = NOW(3), updated_at = NOW(3) "
            + "WHERE id = #{id} AND status = 'PROCESSING' AND locked_by = #{owner}")
    int markDone(@Param("id") Long id, @Param("owner") String owner);
}
