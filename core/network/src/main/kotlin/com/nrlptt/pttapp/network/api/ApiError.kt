package com.nrlptt.pttapp.network.api

import java.io.IOException

class ApiError(
    message: String,
    val code: Int? = null,
    val httpStatus: Int? = null,
    val authenticationFailed: Boolean = false,
) : IOException(message)

enum class NrlOperation(val path: String, val method: String = "POST", val authenticated: Boolean = true) {
    PLATFORM_LIST("/platform/list", authenticated = false),
    USER_LOGIN("/user/login", authenticated = false),
    OIDC_CONFIG("/user/oidc/config", "GET", authenticated = false),
    USER_INFO("/user/info", "GET"),
    USER_PASSWORD("/user/password"),
    GROUP_LIST("/group/list/mini"),
    GROUP_CREATE("/group/create"),
    GROUP_UPDATE("/group/update"),
    GROUP_DELETE("/group/delete"),
    GROUP_GET("/group/get", authenticated = false),
    DEVICE_GET("/device/get", authenticated = false),
    MY_DEVICES("/device/mydevlist"),
    DEVICE_DB_LIST("/device/db/list"),
    DEVICE_QUERY("/device/query"),
    DEVICE_AT("/device/at"),
    DEVICE_UPDATE("/device/update"),
    DEVICE_DELETE("/device/delete"),
    USER_LIST("/user/list"),
    USER_CREATE("/user/create"),
    USER_UPDATE("/user/update"),
    USER_DELETE("/user/delete"),
    REG_LIST("/user/reg/list"),
    REG_ADD("/user/reg/add"),
    REG_DELETE("/user/reg/delete"),
    SERVER_LIST("/server/list"),
    SERVER_CREATE("/server/create"),
    SERVER_UPDATE("/server/update"),
    SERVER_DELETE("/server/delete");

    val optionalAuthentication: Boolean get() = this == GROUP_GET || this == DEVICE_GET
}
