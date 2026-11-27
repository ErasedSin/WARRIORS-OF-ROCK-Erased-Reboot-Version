# rewor - ReXGlue Recompiled Project
#
# SDK boilerplate lives in generated/rexglue.cmake, which 'rexglue codegen'
# writes. Run codegen once before the first configure:
#   rexglue codegen rewor_manifest.toml
#
# The project is named 'rewor' without the underscore because the SDK strips
# separators from the name when it writes generated/rexglue.cmake.

cmake_minimum_required(VERSION 3.25)
project(rewor LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 23)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(NOT EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/generated/rexglue.cmake")
    message(FATAL_ERROR
        "generated/rexglue.cmake not found. Run 'rexglue codegen rewor_manifest.toml' "
        "from the project root first.")
endif()
include(generated/rexglue.cmake)

# A cross build (Android) installs an SDK whose rexglue runs on the target, not
# here; the codegen then runs with the build machine's rexglue instead.
set(REWOR_HOST_REXGLUE "" CACHE FILEPATH "rexglue for the build machine (cross builds)")
if(REWOR_HOST_REXGLUE AND TARGET rex::rexglue)
    set_target_properties(rex::rexglue PROPERTIES
        IMPORTED_LOCATION "${REWOR_HOST_REXGLUE}"
        IMPORTED_LOCATION_RELEASE "${REWOR_HOST_REXGLUE}")
endif()

include(FetchContent)
if(ANDROID)
    set(REWOR_ENABLE_DISCORD_RPC OFF)
endif()
option(REWOR_ENABLE_DISCORD_RPC "Enable Discord Rich Presence via discord-rpc" ON)
if(REWOR_ENABLE_DISCORD_RPC)
    set(BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
    set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
    set(CMAKE_POLICY_VERSION_MINIMUM 3.5)
    set(CLANG_FORMAT_CMD OFF CACHE STRING "" FORCE)
    FetchContent_Declare(discord_rpc
        GIT_REPOSITORY https://github.com/discord/discord-rpc.git
        GIT_TAG v3.4.0
    )
    FetchContent_MakeAvailable(discord_rpc)
endif()

set(REWOR_SOURCES
    src/main.cpp
    src/discord_rpc.cpp
    src/sampler.cpp
    src/thread_waits.cpp
    src/options_menu.cpp
    src/notcd.cpp
    src/dlc.cpp
    src/mic.cpp
    src/online.cpp
    src/timer.cpp
    src/intro.cpp
    src/quit_prompt.cpp
    src/framerate.cpp
    src/profile_picture.cpp
)

if(WIN32)
    list(APPEND REWOR_SOURCES app_icon.rc)
    add_executable(rewor WIN32 ${REWOR_SOURCES})
elseif(ANDROID)
    # SDLActivity loads libmain.so and calls its SDL_main.
    add_library(rewor SHARED ${REWOR_SOURCES})
    set_target_properties(rewor PROPERTIES OUTPUT_NAME main)
    target_link_options(rewor PRIVATE -Wl,--no-undefined)
else()
    add_executable(rewor ${REWOR_SOURCES})
endif()

rexglue_setup_target(rewor GPU_PLUGINS xenos)

# NativeXRenderer (https://github.com/ElGuslml/NativeXRenderer, MIT): draws the
# game natively in Vulkan instead of emulating the Xbox 360 GPU. It compiles
# the SDK's graphics sources, so it needs the SDK built from its source tree
# (REXSDK_DIR) with its recomp changes. The hooks and the device layouts are in
# src/native_x_renderer_wor.cpp; the native_x_renderer cvar turns it on.
option(REWOR_NATIVE_X_RENDERER "Build NativeXRenderer (needs REXSDK_DIR)" ON)
set(REWOR_NATIVE_X_RENDERER_DIR "${CMAKE_CURRENT_SOURCE_DIR}/native_x_renderer" CACHE PATH
    "NativeXRenderer source tree, with thirdparty/diligent-core")
if(REWOR_NATIVE_X_RENDERER AND REXSDK_DIR AND EXISTS "${REWOR_NATIVE_X_RENDERER_DIR}/CMakeLists.txt")
    add_subdirectory("${REWOR_NATIVE_X_RENDERER_DIR}" native_x_renderer)
    target_sources(rewor PRIVATE src/native_x_renderer_wor.cpp)
    target_link_libraries(rewor PRIVATE native_x_renderer)
    target_compile_definitions(rewor PRIVATE REWOR_HAS_NATIVE_X_RENDERER=1)
    native_x_renderer_copy_runtime(rewor)
    message(STATUS "NativeXRenderer: ${REWOR_NATIVE_X_RENDERER_DIR}")
elseif(REWOR_NATIVE_X_RENDERER)
    message(STATUS "NativeXRenderer left out: it needs REXSDK_DIR and ${REWOR_NATIVE_X_RENDERER_DIR}")
endif()

if(REWOR_ENABLE_DISCORD_RPC)
    target_link_libraries(rewor PRIVATE discord-rpc)
    target_compile_definitions(rewor PRIVATE REWOR_HAS_DISCORD_RPC=1)
endif()

option(REWOR_DEV "Enable developer logging (TRACE, StubTracker)" OFF)
if(REWOR_DEV)
    target_compile_definitions(rewor PRIVATE REWOR_DEV=1)
endif()

if(NOT ANDROID)
    set_target_properties(rewor PROPERTIES OUTPUT_NAME "Guitar Hero Warriors of Rock")
endif()

# A linker map next to the exe: it names the function at each address, which
# turns the samples of rewor_sample_file (src/main.cpp) into guest functions.
if(WIN32 AND CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    target_link_options(rewor PRIVATE "LINKER:/MAP:${CMAKE_BINARY_DIR}/rewor.map")
endif()

# The CRT init hook in main.cpp relies on __try/__except catching hardware
# faults, which needs asynchronous exception handling.
if(WIN32)
    if(MSVC AND NOT CMAKE_CXX_COMPILER_ID MATCHES "Clang")
        target_compile_options(rewor PRIVATE /EHa)
    elseif(CMAKE_CXX_COMPILER_ID MATCHES "Clang")
        target_compile_options(rewor PRIVATE -fasync-exceptions)
    endif()
endif()

# Profile-guided optimization (clang). REWOR_PGO_GENERATE builds an exe that
# records which code the game runs; REWOR_PGO_PROFILE is the merged .profdata
# from such a run, and the game code is then laid out and inlined for it
# (about +30% FPS in a song on a 2-core notebook). Only the game targets get
# it, not the SDK or NativeXRenderer. A profile from older generated code still
# works: functions that changed are just built without it.
option(REWOR_PGO_GENERATE "Build an instrumented exe that writes a PGO profile" OFF)
set(REWOR_PGO_PROFILE "" CACHE FILEPATH "Merged .profdata for profile-guided optimization")
set(_rewor_pgo_targets rewor)
if(TARGET rewor_recomp)
    list(APPEND _rewor_pgo_targets rewor_recomp)
endif()
if(REWOR_PGO_GENERATE AND CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    foreach(_t IN LISTS _rewor_pgo_targets)
        target_compile_options(${_t} PRIVATE -fprofile-instr-generate)
    endforeach()
    target_link_options(rewor PRIVATE -fprofile-instr-generate)
    target_sources(rewor PRIVATE src/pgo_dump.cpp)
    message(STATUS "PGO: instrumented build")
elseif(REWOR_PGO_PROFILE AND CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    if(NOT EXISTS "${REWOR_PGO_PROFILE}")
        message(FATAL_ERROR "REWOR_PGO_PROFILE not found: ${REWOR_PGO_PROFILE}")
    endif()
    foreach(_t IN LISTS _rewor_pgo_targets)
        target_compile_options(${_t} PRIVATE
            "-fprofile-instr-use=${REWOR_PGO_PROFILE}"
            -Wno-profile-instr-unprofiled -Wno-profile-instr-out-of-date -Wno-backend-plugin)
        # Ninja does not see the profile as an input; this rebuilds the game
        # code when it changes.
        get_target_property(_srcs ${_t} SOURCES)
        set_property(SOURCE ${_srcs} APPEND PROPERTY OBJECT_DEPENDS "${REWOR_PGO_PROFILE}")
    endforeach()
    message(STATUS "PGO: ${REWOR_PGO_PROFILE}")
endif()
