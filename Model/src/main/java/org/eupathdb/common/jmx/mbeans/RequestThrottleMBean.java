package org.eupathdb.common.jmx.mbeans;

public interface RequestThrottleMBean {

  String getConfig();

  String getStatus();

  boolean isEnabled();

  void setEnabled(boolean enabled);

}
