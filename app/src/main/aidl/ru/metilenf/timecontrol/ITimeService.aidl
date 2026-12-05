package ru.metilenf.timecontrol;

interface ITimeService {

    String checkIdentity() = 0;

    String getSystemTime() = 1;

    String getAutoTime() = 2;

    String setAutoTime(boolean enabled) = 3;

    String addTime(int hours, int tensOfMinutes, int minutes) = 4;

    void destroy() = 16777114;
}
