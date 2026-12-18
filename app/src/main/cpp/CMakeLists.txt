cmake_minimum_required(VERSION 3.4.1)

set(CMAKE_CXX_STANDARD 17)

set(C_FLAGS "-Werror=format -Werror=format-security -fstack-protector-strong -D_FORTIFY_SOURCE=2 -fdata-sections -ffunction-sections -fno-exceptions -fno-rtti")
set(LINKER_FLAGS "-Wl,--hash-style=both -Wl,--build-id=none -Wl,-z,relro -Wl,-z,now -Wl,-z,noexecstack -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384")

if (NOT CMAKE_BUILD_TYPE STREQUAL "Debug")
    message("Builing Release...")

    set(C_FLAGS "${C_FLAGS} -O2 -fvisibility=hidden -fvisibility-inlines-hidden")
    set(LINKER_FLAGS "${LINKER_FLAGS} -Wl,-exclude-libs,ALL -Wl,--gc-sections")
else()
    message("Builing Debug...")

    add_definitions(-DDEBUG)
endif ()

set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} ${C_FLAGS}")
set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} ${C_FLAGS}")

set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} ${LINKER_FLAGS}")
set(CMAKE_MODULE_LINKER_FLAGS "${CMAKE_MODULE_LINKER_FLAGS} ${LINKER_FLAGS}")
set(CMAKE_EXE_LINKER_FLAGS "${CMAKE_EXE_LINKER_FLAGS} ${LINKER_FLAGS}")

find_library(log-lib log)

add_library(am SHARED
        AhoCorasick.cpp
        io_github_muntashirakon_algo_AhoCorasick.cpp
        io_github_muntashirakon_AppManager_utils_CpuUtils.cpp
        io_github_muntashirakon_compat_system_OsCompat.cpp)

target_link_libraries(am ${log-lib})

if (NOT CMAKE_BUILD_TYPE STREQUAL "Debug")
    add_custom_command(TARGET am POST_BUILD
            COMMAND ${CMAKE_STRIP} --remove-section=.comment "${CMAKE_LIBRARY_OUTPUT_DIRECTORY}/libam.so")
endif ()

# The launcher root starts the local server with (upstream App Manager 07c7199). It's an executable
# named like a library, so the APK carries it under lib/ and the system extracts it into the app's
# library folder, where only the system can write.
add_executable(run_server run_server.c)

set_target_properties(run_server PROPERTIES
        PREFIX "lib"
        SUFFIX ".so"
        POSITION_INDEPENDENT_CODE ON
        LINK_FLAGS "-pie")

if (NOT CMAKE_BUILD_TYPE STREQUAL "Debug")
    add_custom_command(TARGET run_server POST_BUILD
            COMMAND ${CMAKE_STRIP} --remove-section=.comment "$<TARGET_FILE:run_server>")
endif ()
