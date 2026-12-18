package com.github.gcolin.platform;

public interface CronRunnable {

    String id();

    CronRunResult run() throws Exception;
}
