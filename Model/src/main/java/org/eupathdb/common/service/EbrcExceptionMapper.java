package org.eupathdb.common.service;

import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.Response.Status;

import org.eupathdb.common.service.filter.requestthrottle.UserRequestThrottleFilter;
import org.gusdb.fgputil.db.pool.ConnectionAcquisitionException;
import org.gusdb.wdk.service.filter.RequestLoggingFilter;
import org.gusdb.wdk.service.provider.ExceptionMapper;

/**
 * Handles special VEuPathDB runtime exceptions that we want to cause service
 * return codes of 400 even though they happen in places where all user input
 * should already be validated.
 * 
 * @author rdoherty
 */
public class EbrcExceptionMapper extends ExceptionMapper {

  @Override
  public Response toResponse(Exception e) {

    // handle PostValidationUserException
    if (e instanceof PostValidationUserException) {
      return logResponse(e, Response.status(Status.BAD_REQUEST)
          .type(MediaType.TEXT_PLAIN).entity(createCompositeExceptionMessage(e)).build());
    }

    // handle ConnectionAcquisitionException
    if (e instanceof ConnectionAcquisitionException) {
      ConnectionAcquisitionException cae = (ConnectionAcquisitionException)e;

      // log to WDK service access log
      RequestLoggingFilter.LOG.info("Request failed due to database pool exhaustion.");

      // add to prometheus
      UserRequestThrottleFilter.logDbConnectionPoolExhaused(cae.getDbName());

      // return 503 response
      return Response.status(Status.SERVICE_UNAVAILABLE).build();
    }

    // let WDK handle any other exception
    return super.toResponse(e);
  }
}
