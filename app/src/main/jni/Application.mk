APP_ABI := arm64-v8a armeabi-v7a x86_64
APP_PLATFORM := android-24
APP_STL := c++_static
APP_CPPFLAGS := -std=c++17 -O2 -fvisibility=hidden -fno-rtti -Wall -Wextra -Wno-unused-parameter
APP_LDFLAGS := -Wl,-z,max-page-size=16384 -Wl,--gc-sections
