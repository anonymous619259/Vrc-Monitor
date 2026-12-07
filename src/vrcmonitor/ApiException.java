package vrcmonitor;

import java.io.IOException;

/** The VRChat API answered with an HTTP error. */
final class ApiException extends IOException {
    final int code;

    ApiException(int code, String message) {
        super(message);
        this.code = code;
    }

    /** True for 401: the session is missing, expired or not fully verified. */
    boolean isAuthError() { return code == 401; }
}
