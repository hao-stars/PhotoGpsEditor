# PhotoGpsEditor

安卓照片 EXIF-GPS 编辑工具，绕过系统媒体库位置脱敏，读写图片 GPS 元数据，支持经纬度反向解析获取中文地名，兼容 JPG、HEIC。

## 为什么做这个

从 Android 10 开始，任何应用通过 `content://` 读取其他应用的照片时，MediaProvider 返回的都是**去掉定位信息的脱敏副本**。所以在普通相册类 App 里，手机相机拍的照片往往读不到经纬度——不是照片没有位置，而是系统主动抹掉的。

要拿到原图元数据，必须同时做两件事：

1. 在 `AndroidManifest.xml` 声明 `ACCESS_MEDIA_LOCATION`，并在运行时获得授权；
2. 用 `MediaStore.setRequireOriginal(uri)` 打开这个 Uri。

本项目就是这么实现的。另外，从文件管理器选择的照片会直接按真实路径 `/storage/emulated/0/...` 读取，进一步绕开 MediaStore。

## 功能

- 读取图片 EXIF：拍摄时间、相机厂商、机型、镜头、光圈、快门、ISO、焦距、闪光灯、白平衡、方向、原始 GPS 字符串
- 读取 GPS 经纬度，自动转成中文地名（OpenStreetMap / Photon 反向地理编码）
- 地图选点写入位置（高德底图，支持普通图 / 卫星图切换）
- 地名搜索定位
- 单张 / 多选 / 整个文件夹批量写入 GPS
- 写入时保留原始拍摄时间，不会把时间刷成"现在"
- 写入前后各留一份副本，校验失败自动恢复原图

## 权限说明

| 权限 | 用途 |
|---|---|
| `READ_MEDIA_IMAGES` | 读取照片（Android 13+） |
| `READ_EXTERNAL_STORAGE` | 读取照片（Android 12 及以下，maxSdkVersion=32） |
| `ACCESS_MEDIA_LOCATION` | 读取照片内嵌的位置元数据，缺这个只能拿到脱敏副本 |
| `INTERNET` / `ACCESS_NETWORK_STATE` | 地图瓦片、地名搜索、反向地理编码 |

没有广告 SDK，没有统计上报，没有通讯录访问。

## 编译

用 Android Studio 打开根目录，Gradle 同步后直接构建。

- `compileSdk 34`，`minSdk 24`，`targetSdk 34`
- 语言：Java 17
- 依赖：`androidx.exifinterface:exifinterface:1.3.7`

## 已知限制

- 反向地名查询需要联网，离线时只显示经纬度
- 部分机型/相机本身不写 GPS，这类照片读出来就是空
- 地图瓦片来自高德，仅供个人自用
- HEIC 的写入依赖 `androidx.exifinterface` 的支持程度，写入失败会自动回滚原图

## 协议

Apache-2.0。仅供个人学习自用，请勿用于篡改他人照片元数据。
