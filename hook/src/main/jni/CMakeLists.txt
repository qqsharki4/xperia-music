cmake_minimum_required(VERSION 3.28)
project(xhook)
set(CMAKE_CXX_STANDARD 23)
set(CMAKE_CXX_SCAN_FOR_MODULES OFF)

# Папка стоит на месте test/ в исходниках LSPlant
set(ROOT ${CMAKE_CURRENT_SOURCE_DIR}/../../../..)
set(LSPLANT_BUILD_SHARED OFF CACHE BOOL "" FORCE)
add_subdirectory(${ROOT}/lsplant/src/main/jni lsplant)
set(XDL ${ROOT}/xdl)
set(XDL_SRC ${XDL}/external/xDL/xdl/src/main/cpp)

find_package(dobby REQUIRED CONFIG)
add_library(xhook SHARED xhook.cpp ${XDL}/xdl.c ${XDL_SRC}/xdl_iterate.c ${XDL_SRC}/xdl_linker.c ${XDL_SRC}/xdl_lzma.c ${XDL_SRC}/xdl_util.c)
target_include_directories(xhook PRIVATE ${XDL} ${XDL_SRC} ${XDL_SRC}/include ${ROOT}/lsplant/src/main/jni/include)
target_link_libraries(xhook PRIVATE log dobby::dobby lsplant_static)
target_link_options(xhook PRIVATE -Wl,--exclude-libs,ALL -Wl,--gc-sections)
