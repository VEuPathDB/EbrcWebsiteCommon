package org.eupathdb.common.jmx.mbeans;

import org.eupathdb.common.service.filter.requestthrottle.UserRequestThrottleFilter;

public class RequestThrottle implements RequestThrottleMBean {

  @Override
  public String getConfig() {
    return UserRequestThrottleFilter.getThrottleConfigDisplay();
  }

  @Override
  public String getStatus() {
    return UserRequestThrottleFilter.getThrottleStatusDisplay();
  }

  @Override
  public boolean isEnabled() {
    return UserRequestThrottleFilter.isEnabled();
  }

  @Override
  public void setEnabled(boolean enabled) {
    UserRequestThrottleFilter.setEnabled(enabled);
  }

}
