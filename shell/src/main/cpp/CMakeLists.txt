cmake_minimum_required(VERSION 3.22.1)

project(ghostpoker_jni C)

# 系统属性枚举测试库（app/src/main/cpp/system_props.c），普通 app 权限即可工作。
add_library(sysprops SHARED system_props.c)
target_compile_options(sysprops PRIVATE -Wall -Wextra)
target_link_libraries(sysprops PRIVATE log)
