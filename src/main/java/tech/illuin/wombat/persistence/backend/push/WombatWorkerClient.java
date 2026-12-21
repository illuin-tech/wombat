package tech.illuin.wombat.persistence.backend.push;

import feign.Headers;
import feign.Param;
import feign.RequestLine;
import tech.illuin.wombat.engine.worker.WorkerInfo;

public interface WombatWorkerClient
{
    @RequestLine("PUT /api/workers/{worker}")
    @Headers("Content-Type: application/json")
    void report(@Param("worker") String worker, WorkerInfo info);
}
