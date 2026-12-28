package com.caleb.mando;
interface IPadService {
    void destroy() = 16777114;
    boolean open() = 1;
    void report(int buttons, int lx, int ly, int rx, int ry, int lt, int rt, int hat) = 2;
}
