package org.eupathdb.common.service.filter.requestthrottle;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.log4j.Logger;
import org.gusdb.fgputil.events.Events;
import org.gusdb.fgputil.logging.ThreadLocalLoggingVars;
import org.gusdb.fgputil.runtime.ThreadUtil;
import org.gusdb.wdk.errors.ErrorContext;
import org.gusdb.wdk.errors.ErrorContext.ErrorLocation;
import org.gusdb.wdk.errors.ServerErrorBundle;
import org.gusdb.wdk.events.ErrorEvent;
import org.gusdb.wdk.model.WdkModel;

public class RequestTracker {

  private static final Logger LOG = Logger.getLogger(RequestTracker.class);

  /*========================================================
   * Track registration and unregistration of requests
   *========================================================*/

  private static final Map<Integer,Long> REQUEST_MAP = new ConcurrentHashMap<>();
  
  public static void registerRequest() {
    if (IS_INITIALIZED.get()) {
      REQUEST_MAP.put(
          Integer.valueOf(ThreadLocalLoggingVars.getRequestId()), // request ID
          System.currentTimeMillis()                              // insertion timestamp
      );
    }
  }

  public static void unregisterRequest() {
    if (IS_INITIALIZED.get()) {
      REQUEST_MAP.remove(
          Integer.valueOf(ThreadLocalLoggingVars.getRequestId()) // request ID
      );
    }
  }

  /*========================================================
   * Background thread reports on requests not answered
   * in a reasonable amount of time
   *========================================================*/

  private static final long TIME_BETWEEN_MONITOR_CHECKS_MS = 30 /* seconds */ * 1000;
  private static final long REQUEST_DURATION_TOO_LONG_MS = 15 /* minutes */ * 60 * 1000;

  private static AtomicBoolean IS_INITIALIZED = new AtomicBoolean(false);
  private static ExecutorService THREAD_MGR;

  public static void init(WdkModel wdkModel) {
    THREAD_MGR = Executors.newFixedThreadPool(1);
    THREAD_MGR.execute(() -> {
      while (!Thread.interrupted()) {

        // sleep between checks; break if interrupted
        if (ThreadUtil.sleep(TIME_BETWEEN_MONITOR_CHECKS_MS)) {
          break;
        }

        // snapshot current state
        List<Long> startTimes = new ArrayList<>(REQUEST_MAP.values());
        
        // check current request durations and collect count of those over limit
        int numRequestsOverLimit = 0;
        long now = System.currentTimeMillis();
        for (Long startTime : startTimes) {
          if (startTime + REQUEST_DURATION_TOO_LONG_MS < now) {
            numRequestsOverLimit++;
          }
        }

        // log and send alert if any over limit
        if (numRequestsOverLimit > 0) {
          String message = "ALERT! Concurrent request tracking detected " + numRequestsOverLimit +
              " requests over the duration limit (" + REQUEST_DURATION_TOO_LONG_MS + "ms).  This " +
                  "is likely to affect request throttling and may effectively bring down sites " +
                  "because the webapp thinks there are too many concurrent requests.";
          LOG.error(message);
          try {
            Events.trigger(new ErrorEvent(
                new ServerErrorBundle(new RuntimeException(message)),
                new ErrorContext(wdkModel, ErrorLocation.WDK_SERVICE)));
          }
          catch (Exception e) {
            LOG.error("Error triggering error email for request tracking discrepancy.", e);
          }
        }
        else {
          LOG.trace("Tracked concurrent requests; found none with duration over the limit (" + REQUEST_DURATION_TOO_LONG_MS + "ms).");
        }
      }
    });
    IS_INITIALIZED.set(true);
  }

  public static void destroy() {
    if (IS_INITIALIZED.get())
      THREAD_MGR.shutdownNow();
  }
}
