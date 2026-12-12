package com.droid.dolphy;

interface IUidPrivilegeService {
    void destroy() = 16777114;
    int grantSecureSettings(String packageName) = 1;
    int setNfcEnabled(boolean enabled) = 2;
}
