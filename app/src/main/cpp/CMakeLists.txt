cmake_minimum_required(VERSION 4.1)
project(AndroidTVRDP LANGUAGES C)

get_filename_component(FREERDP_SOURCE_DIR
  "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/FreeRDP" ABSOLUTE)
set(upstream "${FREERDP_SOURCE_DIR}/client/Android")
set(bridge "${upstream}/Studio/freeRDPCore/src/main/cpp")
if(NOT EXISTS "${bridge}/android_freerdp.c")
  message(FATAL_ERROR "Initialize the FreeRDP submodule with git submodule update --init --recursive.")
endif()

# Keep the downloads and native output isolated for each ABI and build type.
set(helpers "${CMAKE_CURRENT_BINARY_DIR}/android-cmake")
file(COPY "${upstream}/cmake/" DESTINATION "${helpers}")
file(GLOB modules "${helpers}/External*.cmake")
foreach(module IN LISTS modules)
  file(READ "${module}" source)
  string(REPLACE "\${CMAKE_SOURCE_DIR}/external" "\${CMAKE_BINARY_DIR}/external" source "${source}")
  string(REPLACE "\${CMAKE_CURRENT_LIST_DIR}/../Studio/freeRDPCore/src/main/jniLibs"
    "\${CMAKE_BINARY_DIR}/dependencies" source "${source}")
  string(REPLACE "make -j SHLIB_EXT" "make -j2 SHLIB_EXT" source "${source}")
  string(REPLACE "include(ExternalFreeRDP)" "include(TvSmb2)\ninclude(ExternalFreeRDP)" source "${source}")
  file(WRITE "${module}" "${source}")
endforeach()
list(PREPEND CMAKE_MODULE_PATH "${CMAKE_CURRENT_SOURCE_DIR}" "${helpers}" "${FREERDP_SOURCE_DIR}/cmake")

include(AndroidHelpers)
detect_ndk_root(NDK_ROOT)
detect_ndk_host_platform(NDK_HOST_PLATFORM)
get_android_api_level(NDK_API_LEVEL)
set(CMAKE_INSTALL_LIBDIR lib)
set(WITH_FFMPEG OFF)
set(WITH_OPENH264 OFF)
set(WITH_MEDIACODEC ON)
set(WITH_OPUS OFF)
set(WITH_WEBP OFF)
set(WITH_JPEG OFF)
set(WITH_PNG OFF)
set(WITH_CJSON OFF)
# Keep JNI and Java debuggable while profiling optimized native libraries.
option(OPTIMIZE_DEBUG_FREERDP "Use optimized native dependencies in debug APKs" OFF)
block(SCOPE_FOR VARIABLES PROPAGATE DEPS_INSTALL_DIR)
  if(OPTIMIZE_DEBUG_FREERDP AND CMAKE_BUILD_TYPE STREQUAL "Debug")
    set(CMAKE_BUILD_TYPE RelWithDebInfo)
  endif()
  include(ExternalDeps)
endblock()

# Gradle packages imported libraries linked to the JNI target.
foreach(dependency IN ITEMS crypto ssl uriparser smb2)
  set(binary "${DEPS_INSTALL_DIR}/lib/lib${dependency}.so")
  add_custom_command(OUTPUT "${CMAKE_CURRENT_BINARY_DIR}/lib${dependency}.so"
    COMMAND "${CMAKE_COMMAND}" -E copy_if_different "${binary}"
            "${CMAKE_CURRENT_BINARY_DIR}/lib${dependency}.so"
    DEPENDS freerdp)
  add_custom_target(package-${dependency} DEPENDS "${CMAKE_CURRENT_BINARY_DIR}/lib${dependency}.so")
  add_library(${dependency}-runtime SHARED IMPORTED)
  set_target_properties(${dependency}-runtime PROPERTIES
    IMPORTED_LOCATION "${CMAKE_CURRENT_BINARY_DIR}/lib${dependency}.so")
  add_dependencies(${dependency}-runtime package-${dependency})
endforeach()

set(android_client "${bridge}/android_freerdp.c")
# Apply the patch to the build-tree copy of the Android bridge.
set(input_patch "${CMAKE_CURRENT_SOURCE_DIR}/android-input-first.patch")
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${input_patch}" "${android_client}")
find_program(PATCH_EXECUTABLE patch REQUIRED NO_CMAKE_FIND_ROOT_PATH)
execute_process(
  COMMAND "${PATCH_EXECUTABLE}" --batch --forward --fuzz=0
          -o "${CMAKE_CURRENT_BINARY_DIR}/android_freerdp.c" "${android_client}" -i "${input_patch}"
  COMMAND_ERROR_IS_FATAL ANY)
set(android_client "${CMAKE_CURRENT_BINARY_DIR}/android_freerdp.c")

add_library(freerdp-android SHARED
  "${bridge}/android_cliprdr.c"
  "${bridge}/android_disp.c"
  "${bridge}/android_event.c"
  "${android_client}"
  "${bridge}/android_jni_callback.c"
  "${bridge}/android_jni_utils.c"
  "${bridge}/android_rail.c"
  session.c)
target_include_directories(freerdp-android PRIVATE "${bridge}" "${CMAKE_CURRENT_SOURCE_DIR}")
target_link_libraries(freerdp-android PRIVATE freerdp3-lib freerdp-client3-lib winpr3-lib
  ssl-runtime crypto-runtime uriparser-runtime smb2-runtime log dl jnigraphics)
