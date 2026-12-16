package org.eupathdb.common.service;

import java.sql.Connection;
import java.sql.SQLException;

import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Response;

import org.gusdb.fgputil.runtime.ThreadUtil;
import org.gusdb.wdk.service.service.AbstractWdkService;

@Path("/sleep")
public class SleepService extends AbstractWdkService {

  private static final String SLEEP_MS_PARAM = "ms";
  private static final String CONNECTION_OPEN_MS_PARAM = "connection_open_ms";
  
  @GET
  @Path("db-r")
  public Response sleep1(
      @QueryParam(SLEEP_MS_PARAM) @DefaultValue("0") Long sleepMs,
      @QueryParam(CONNECTION_OPEN_MS_PARAM) Long connectionOpenMs
  ) throws SQLException {
    return performSleep(sleepMs, connectionOpenMs);
  }

  @GET
  @Path("db-g")
  public Response sleep2(
      @QueryParam(SLEEP_MS_PARAM) @DefaultValue("0") Long sleepMs,
      @QueryParam(CONNECTION_OPEN_MS_PARAM) Long connectionOpenMs
  ) throws SQLException {
    return performSleep(sleepMs, connectionOpenMs);
  }

  @GET
  @Path("medium")
  public Response sleep3(
      @QueryParam(SLEEP_MS_PARAM) @DefaultValue("0") Long sleepMs,
      @QueryParam(CONNECTION_OPEN_MS_PARAM) @DefaultValue("0") Long connectionOpenMs
  ) throws SQLException {
    return performSleep(sleepMs, connectionOpenMs);
  }

  @GET
  @Path("fast")
  public Response sleep4(
      @QueryParam(SLEEP_MS_PARAM) @DefaultValue("0") Long sleepMs,
      @QueryParam(CONNECTION_OPEN_MS_PARAM) @DefaultValue("0") Long connectionOpenMs
  ) throws SQLException {
    return performSleep(sleepMs, connectionOpenMs);
  }


  private Response performSleep(Long sleepMs, Long connectionOpenMs) throws SQLException {

    // make sure connection ms has a value and is no more than sleep ms
    if (connectionOpenMs == null || connectionOpenMs > sleepMs)
      connectionOpenMs = sleepMs;

    // if 0 connection ms, no need to open connection; just sleep and return
    if (connectionOpenMs == 0) {
      ThreadUtil.sleep(sleepMs);
      return Response.noContent().build();
    }

    // open connection and sleep for connection ms
    try (Connection conn = getWdkModel().getAppDb().getDataSource().getConnection()) {
      ThreadUtil.sleep(connectionOpenMs);
    }

    // if any sleep ms remain after connection ms, sleep for the difference
    if (sleepMs > connectionOpenMs) {
      ThreadUtil.sleep(sleepMs - connectionOpenMs);
    }

    return Response.noContent().build();
  }
}
