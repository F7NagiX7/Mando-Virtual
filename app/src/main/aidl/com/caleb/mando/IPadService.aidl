package com.caleb.mando;
interface IPadService {
    void destroy() = 16777114;
    boolean open(boolean keyboard) = 1;
    void write(in byte[] data) = 2;
}
