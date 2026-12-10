package tech.illuin.wombat.persistence.backend.push;

import feign.Headers;
import feign.Param;
import feign.RequestLine;
import tech.illuin.wombat.endpoint.response.Response;
import tech.illuin.wombat.engine.context.asset.InferredProfileSample;

import java.util.List;

public interface WombatProfileClient
{
    @RequestLine("POST /api/workers/{worker}/profiles")
    @Headers("Content-Type: application/json")
    Response<Integer> push(@Param("worker") String worker, List<InferredProfileSample> samples);
}
