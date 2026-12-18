package com.github.gcolin.platform;

import java.time.LocalDateTime;

public class CronJob {

    private String id;
    private boolean enabled = false;
    private int hourOfDay = 3;
    private CronScheduleKind scheduleKind = CronScheduleKind.DAILY;
    private LocalDateTime lastRunAt;
    private String lastStatus;
    private String lastMessage;

    public CronJob() {}

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getHourOfDay() {
        return hourOfDay;
    }

    public void setHourOfDay(int hourOfDay) {
        this.hourOfDay = hourOfDay;
    }

    public CronScheduleKind getScheduleKind() {
        return scheduleKind;
    }

    public void setScheduleKind(CronScheduleKind scheduleKind) {
        this.scheduleKind = scheduleKind;
    }

    public LocalDateTime getLastRunAt() {
        return lastRunAt;
    }

    public void setLastRunAt(LocalDateTime lastRunAt) {
        this.lastRunAt = lastRunAt;
    }

    public String getLastStatus() {
        return lastStatus;
    }

    public void setLastStatus(String lastStatus) {
        this.lastStatus = lastStatus;
    }

    public String getLastMessage() {
        return lastMessage;
    }

    public void setLastMessage(String lastMessage) {
        this.lastMessage = lastMessage;
    }
}
