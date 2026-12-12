package org.eupathdb.common.service;

import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.core.Response;

import org.eupathdb.common.service.filter.requestthrottle.UserRequestThrottleFilter;
import org.gusdb.wdk.service.service.AbstractWdkService;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.json.JsonMapper;

@Path("/")
public class UserRequestThrottleMetaService extends AbstractWdkService {

  public static final String REQUIREMENTS_PATH = "rate-limit-requirements";

  @GET
  @Path(UserRequestThrottleMetaService.REQUIREMENTS_PATH)
  public Response getThrottlingConfig() throws JsonProcessingException {
    if (!UserRequestThrottleFilter.isEnabled()) {
      return Response.ok("Rate limiting is not enabled on this site.").build();
    }
    String responseBody = JsonMapper.builder().build()
        .writerWithDefaultPrettyPrinter()
        .writeValueAsString(UserRequestThrottleFilter.getConfig());
    return Response.ok(responseBody).build();
  }

  @GET
  @Path("rate-limit-status")
  public Response getThrottleStatus() {
    return Response.ok(UserRequestThrottleFilter.getStatisticsSnapshot().toString(2)).build();
  }

}
