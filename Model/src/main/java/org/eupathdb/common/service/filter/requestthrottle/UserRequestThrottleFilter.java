package org.eupathdb.common.service.filter.requestthrottle;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Priority;
import javax.ws.rs.container.ContainerRequestContext;
import javax.ws.rs.container.ContainerResponseContext;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.Response.Status;
import javax.ws.rs.ext.WriterInterceptorContext;

import org.apache.log4j.Logger;
import org.eupathdb.common.service.UserRequestThrottleMetaService;
import org.glassfish.jersey.server.ExtendedUriInfo;
import org.gusdb.fgputil.Tuples.TwoTuple;
import org.gusdb.fgputil.web.HttpMethod;
import org.gusdb.fgputil.web.RequestData;
import org.gusdb.wdk.model.WdkModel;
import org.gusdb.wdk.model.WdkRuntimeException;
import org.gusdb.wdk.model.user.token.TokenStatus;
import org.gusdb.wdk.service.filter.AbstractBookendFilter;
import org.json.JSONObject;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.json.JsonMapper;

import io.prometheus.client.Counter;

@Priority(200)
public class UserRequestThrottleFilter extends AbstractBookendFilter {

  private static final Logger LOG = Logger.getLogger(UserRequestThrottleFilter.class);

  // property keys
  private static final String THROTTLE_ENABLED_MODEL_PROP_KEY = "REQUEST_THROTTLE_ENABLED"; // default is false
  private static final String THROTTLE_FILTERS_PROP_KEY = "concurrent_request_filters_list";

  // constants
  private static final long GUEST_REQUESTS_ID = -1;
  private static final long TOTAL_REQUESTS_ID = -2;

  // special paths
  private static final List<String> PATHS_TO_SKIP = List.of(
      "/system/metrics/prometheus",
      "/system/metrics/count-page-view/{clientPath:.+}",
      "/client-errors"
  );
  private static final List<String> DB_HEAVY_GET_PATHS = List.of(
      // test endpoints
      "/sleep/db-g",
      "/sleep/db-r"
  );
  private static final List<String> DB_HEAVY_POST_PATHS = List.of(
  );

  // prometheus metrics for rejection reasons
  private static final Counter REQUEST_COUNTER = Counter.build()
      .name("wdk_throttle_counts")
      .help("WDK Request Throttle Counts")
      .labelNames("status", "rejection_reason")
      .register();

  // method to call when connection pool is exhausted and rejects request for connection
  public static void logDbConnectionPoolExhaused(String dbName) {
    REQUEST_COUNTER.labels(String.valueOf(Status.SERVICE_UNAVAILABLE.getStatusCode()), dbName.toUpperCase() + "_DB_POOL_EXHAUSTED").inc();
  }

  // global config
  private static AtomicBoolean ENABLED;
  private static UserRequestThrottleFilterConfig CONFIG;

  // method to enable/disable rejections (returns previous value)
  public static boolean setEnabled(boolean enabled) {
    return ENABLED.getAndSet(enabled);
  }

  public static boolean isEnabled() {
    return ENABLED.get();
  }

  public static String getThrottleConfigDisplay() {
    try {
      return JsonMapper.builder().build()
          .writerWithDefaultPrettyPrinter()
          .writeValueAsString(CONFIG);
    }
    catch (JsonProcessingException e) {
      throw new RuntimeException(e);
    }
  }

  public static String getThrottleStatusDisplay() {
    return UserRequestThrottleFilter.getStatisticsSnapshot().toString(2);
  }

  public static JSONObject getStatisticsSnapshot() {
    return new JSONObject()
        .put("registeredUsers", new JSONObject()
            .put("concurrentTotal", getConcurrentStats(CONCURRENT_REQUESTS_REGISTERED.values()))
            .put("concurrentDbHeavy", getConcurrentStats(CONCURRENT_REQUESTS_REGISTERED_DB.values()))
            .put("rateLimiting", new JSONObject()
                .put("capacity", CONFIG.getRegisteredUsers().requestRate().capacity())
                .put("aggregatedState", getRateLimitStats(RATE_LIMITER_REGISTERED.values()))))
        .put("guestUsers", new JSONObject()
            .put("concurrentTotal", CONCURRENT_REQUESTS_GUESTS.getConcurrentRequests())
            .put("concurrentDbHeavy", CONCURRENT_REQUESTS_GUESTS_DB.getConcurrentRequests())
            .put("rateLimiting", getBucketStatus(RATE_LIMITER_GUESTS.getBucketUsage())))
        .put("allRequests", new JSONObject()
            .put("concurrentTotal", CONCURRENT_REQUESTS_TOTAL.getConcurrentRequests())
            .put("concurrentDbHeavy", CONCURRENT_REQUESTS_TOTAL_DB.getConcurrentRequests()));
  }

  private static JSONObject getBucketStatus(TwoTuple<Long, Long> bucketUsage) {
    return new JSONObject()
        .put("usedTokens", bucketUsage.getFirst())
        .put("capacity", bucketUsage.getSecond());
  }

  private static JSONObject getConcurrentStats(Collection<ConcurrentRequestSubfilter> concurrentFilters) {
    return generateStats(concurrentFilters.stream()
        .map(ConcurrentRequestSubfilter::getConcurrentRequests)
        .map(Long::valueOf));
  }

  private static JSONObject getRateLimitStats(Collection<RateLimitSubfilter> rateLimitFilters) {
    return generateStats(rateLimitFilters.stream()
        .map(RateLimitSubfilter::getBucketUsage)   // get each filter's bucket usage
        .filter(usage -> usage.getFirst() > 0)     // filter idle buckets
        .map(TwoTuple::getFirst));                 // use current bucket use
  }

  private static JSONObject generateStats(Stream<Long> valueStream) {
    List<Long> values = valueStream.collect(Collectors.toList());
    long n = values.size();
    long sum = 0;
    for (Long value : values) {
      sum += value;
    }
    double mean = n == 0 ? 0 : (double)sum / (double)n;
    Collections.sort(values);
    int nOver2 = (int)(n / 2);
    double median = n == 0 ? 0 : n % 2 == 1
        /* odd  */ ? (double)values.get(nOver2)
        /* even */ : (values.get(nOver2 - 1) + values.get(nOver2)) / 2.0;
    return new JSONObject()
        .put("n", n)
        .put("mean", mean)
        .put("median", median);
  }

  public interface ThrottleSubfilter {

    public static final int PASSES_FILTER = -1;

    public String getName();
    public int getRejectionHttpStatus();
    public int checkNewRequest();
    public void completeRequest();

    default String getUserLabel(long userId, boolean includeUserId) {
      if (userId == GUEST_REQUESTS_ID) return "GUEST";
      if (userId == TOTAL_REQUESTS_ID) return "TOTAL";
      return "USER_SPECIFIC" + (includeUserId ? "(" + userId + ")" : "");
    }

    default int getRejectionHttpStatus(long userId) {
      return userId == GUEST_REQUESTS_ID || userId == TOTAL_REQUESTS_ID
          ? Status.SERVICE_UNAVAILABLE.getStatusCode()
          : Status.TOO_MANY_REQUESTS.getStatusCode();
    }
  }

  private static class ThrottleSubfilterList extends ArrayList<ThrottleSubfilter> {}

  // concurrent requests tracking
  private static Map<Long,ConcurrentRequestSubfilter> CONCURRENT_REQUESTS_REGISTERED = new ConcurrentHashMap<>();
  private static ConcurrentRequestSubfilter CONCURRENT_REQUESTS_GUESTS;
  private static ConcurrentRequestSubfilter CONCURRENT_REQUESTS_TOTAL;

  // DB-heavy concurrent requests tracking
  private static Map<Long,ConcurrentRequestSubfilter> CONCURRENT_REQUESTS_REGISTERED_DB = new ConcurrentHashMap<>();
  private static ConcurrentRequestSubfilter CONCURRENT_REQUESTS_GUESTS_DB;
  private static ConcurrentRequestSubfilter CONCURRENT_REQUESTS_TOTAL_DB;

  // rate limit tracking
  private static Map<Long,RateLimitSubfilter> RATE_LIMITER_REGISTERED = new ConcurrentHashMap<>();
  private static RateLimitSubfilter RATE_LIMITER_GUESTS;
  //private static RateLimitSubfilter RATE_LIMITER_TOTAL;

  public static void initialize(WdkModel wdkModel) {
    
    try {
      String enabledStr = wdkModel.getProperties().get(THROTTLE_ENABLED_MODEL_PROP_KEY);
      ENABLED = new AtomicBoolean(enabledStr != null && enabledStr.equalsIgnoreCase("TRUE")); // default false
      CONFIG = UserRequestThrottleFilterConfig.readConfig();

      CONCURRENT_REQUESTS_GUESTS = new ConcurrentRequestSubfilter(GUEST_REQUESTS_ID, false, CONFIG.getGuestUsersCombined().inFlightAll());
      CONCURRENT_REQUESTS_TOTAL = new ConcurrentRequestSubfilter(TOTAL_REQUESTS_ID, false, CONFIG.getGlobal().inFlightAll());

      CONCURRENT_REQUESTS_GUESTS_DB = new ConcurrentRequestSubfilter(GUEST_REQUESTS_ID, true, CONFIG.getGuestUsersCombined().inFlightDbHeavy());
      CONCURRENT_REQUESTS_TOTAL_DB = new ConcurrentRequestSubfilter(TOTAL_REQUESTS_ID, true, CONFIG.getGlobal().inFlightDbHeavy());

      RATE_LIMITER_GUESTS = new RateLimitSubfilter(GUEST_REQUESTS_ID, CONFIG.getGuestUsersCombined().requestRate());
      //RATE_LIMITER_TOTAL = new RateLimitSubfilter(GUEST_REQUESTS_ID, CONFIG.getGlobal().requestRate());

      LOG.info(UserRequestThrottleFilter.class.getName() + " successfully configured (enabled = " + ENABLED + ").");
    }
    catch (IOException e) {
      throw new WdkRuntimeException("Could not initialize rate limiters.", e);
    }
  }

  @Override
  protected void onRequestBegin(RequestData request, ExtendedUriInfo uriInfo, WdkModel wdkModel,
      TokenStatus tokenStatus, ContainerRequestContext requestContext) throws IOException {

    // register this request
    RequestTracker.registerRequest();

    // gather information about this request
    Map<String,String> props = wdkModel.getProperties();
    String requirementsUrl = props.get("LOCALHOST") + props.get("REST_SERVICE_BASE_URL") + "/" + UserRequestThrottleMetaService.REQUIREMENTS_PATH;
    String matchedPath = getPathTemplate(uriInfo);

    // since this filter runs before CheckLoginFilter (which will assign a guest if necessary), only
    //   inspect the bearer token to determine if one is passed and if its user is a guest
    boolean isRegisteredUser = tokenStatus.isRegisteredUser();
    long userId = isRegisteredUser ? Long.valueOf(tokenStatus.getLeft().getUserId()) : GUEST_REQUESTS_ID;

    if (isSkippedRequest(request.getMethod(), matchedPath)) {
      // skip filter for certain method/path combos
      return;
    }

    // gather concurrent request filters for this request
    ThrottleSubfilterList filtersToCheck = new ThrottleSubfilterList();

    if (isDbHeavyRequest(request.getMethod(), matchedPath)) {

      // add filter for db-heavy requests by user
      filtersToCheck.add(isRegisteredUser
          ? CONCURRENT_REQUESTS_REGISTERED_DB.computeIfAbsent(userId,
              id -> new ConcurrentRequestSubfilter(id, true, CONFIG.getRegisteredUsers().inFlightDbHeavy()))
          : CONCURRENT_REQUESTS_GUESTS_DB);

      // add filter for total db-heavy concurrent requests (across users)
      filtersToCheck.add(CONCURRENT_REQUESTS_TOTAL_DB);
    }

    // add filter for all concurrent requests by user
    filtersToCheck.add(isRegisteredUser
        ? CONCURRENT_REQUESTS_REGISTERED.computeIfAbsent(userId,
            id -> new ConcurrentRequestSubfilter(id, false, CONFIG.getRegisteredUsers().inFlightAll()))
        : CONCURRENT_REQUESTS_GUESTS);

    // add filter for total concurrent requests (across users)
    filtersToCheck.add(CONCURRENT_REQUESTS_TOTAL);

    // add filter for by-user rate limiting
    filtersToCheck.add(isRegisteredUser
        ? RATE_LIMITER_REGISTERED.computeIfAbsent(userId,
            id -> new RateLimitSubfilter(id, CONFIG.getRegisteredUsers().requestRate()))
        : RATE_LIMITER_GUESTS);

    // add filter for global rate limiting
    //filtersToCheck.add(RATE_LIMITER_TOTAL);

    // check filters in order
    ThrottleSubfilterList filtersToClear = new ThrottleSubfilterList();
    for (ThrottleSubfilter filter : filtersToCheck) {

      // check this filter; if filter causes abort, return
      if (handlePossibleAbort(requestContext, filter, requirementsUrl)) {

        // add rejection to metrics with rejection reason and actual http status code
        REQUEST_COUNTER.labels(String.valueOf(filter.getRejectionHttpStatus()), filter.getName()).inc();

        // set filters that passed (i.e. incremented) on request to be decremented
        request.setAttribute(THROTTLE_FILTERS_PROP_KEY, filtersToClear);
        return;
      }
      else {
        // request passed this filter; add to decrement list
        filtersToClear.add(filter);
      }
    }

    // passed all filters; set on request
    request.setAttribute(THROTTLE_FILTERS_PROP_KEY, filtersToClear);

    LOG.info("Request to " + matchedPath + " from " + (isRegisteredUser ? "registered_user(" + userId + ")" : "guest") + " passed throttling filters and will be processed.");
  }

  /**
   * @param requestContext request context to abort with
   * @param retrySecs calculated retry seconds or PASSES_FILTER
   * @return true if request is aborted, else false
   */
  private static boolean handlePossibleAbort(ContainerRequestContext requestContext, ThrottleSubfilter filter, String requirementsUrl) {
    int retrySecs = filter.checkNewRequest();
    if (retrySecs != ThrottleSubfilter.PASSES_FILTER) {
      // request did not pass filter
      if (ENABLED.get()) {
        requestContext.abortWith(Response
            .status(filter.getRejectionHttpStatus())
            .header(HttpHeaders.RETRY_AFTER, retrySecs)
            .entity("Too Many Requests.  Violates " + filter.getName() + ".  For requirements, see: " + requirementsUrl)
            .build());
      }
      return true;
    }
    return false;
  }

  private static boolean isSkippedRequest(HttpMethod method, String matchedPath) {
    return PATHS_TO_SKIP.contains(matchedPath);
  }

  private static boolean isDbHeavyRequest(HttpMethod method, String matchedPath) {
    switch(method) {
      case GET:
        return DB_HEAVY_GET_PATHS.contains(matchedPath);
      case POST:
        return DB_HEAVY_POST_PATHS.contains(matchedPath);
      default:
        return false;
    }
  }

  @Override
  protected void onResponseBegin(RequestData request, ExtendedUriInfo uriInfo, WdkModel wdkModel,
      TokenStatus tokenStatus, int httpStatus, ContainerResponseContext response, boolean hasResponseBody) {
    if (!hasResponseBody) {
      clearRequestFromFilters(request);
      RequestTracker.unregisterRequest();
    }
  }

  @Override
  protected void performContentWrite(RequestData request, ExtendedUriInfo uriInfo, WdkModel wdkModel,
      TokenStatus tokenStatus, Optional<Integer> httpStatus, WriterInterceptorContext writerContext) throws IOException {
    try {
      writerContext.proceed();
    }
    finally {
      // clear request even if writing fails
      clearRequestFromFilters(request);
      RequestTracker.unregisterRequest();
    }
  }

  private void clearRequestFromFilters(RequestData request) {
    ThrottleSubfilterList filters = (ThrottleSubfilterList)request.removeAttribute(THROTTLE_FILTERS_PROP_KEY);
    if (filters != null) { // happens if request aborts before hitting this filter
      for (ThrottleSubfilter filter : filters) {
        filter.completeRequest();
      }
    }
  }
}
