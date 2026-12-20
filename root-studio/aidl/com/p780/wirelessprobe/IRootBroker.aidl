package com.p780.wirelessprobe;

import android.os.Bundle;

interface IRootBroker {
    Bundle query();
    Bundle request();
    Bundle execute(String command, int timeoutMs);
}
