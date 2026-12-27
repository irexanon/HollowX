LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE := hollow_native
LOCAL_SRC_FILES := plt_hook.cpp hollow_native.cpp
LOCAL_LDLIBS := -llog -ldl
LOCAL_CPPFLAGS += -std=c++17 -O2 -fvisibility=hidden -fno-rtti
LOCAL_LDFLAGS += -Wl,-z,max-page-size=16384
include $(BUILD_SHARED_LIBRARY)
