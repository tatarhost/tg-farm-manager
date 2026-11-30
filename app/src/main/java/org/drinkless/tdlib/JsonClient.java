//
// Copyright Aliaksei Levin (levlam@telegram.org), Arseny Smirnov (arseny30@gmail.com) 2014-2026
// Distributed under the Boost Software License, Version 1.0.
// https://www.boost.org/LICENSE_1_0.txt
//
package org.drinkless.tdlib;

/** Minimal Java bridge for TDLib's JSON interface. */
public final class JsonClient {
    static {
        System.loadLibrary("tdjsonjava");
    }

    public static native int createClientId();
    public static native void send(int clientId, String request);
    public static native String receive(double timeout);
    public static native String execute(String request);

    private JsonClient() {}
}
