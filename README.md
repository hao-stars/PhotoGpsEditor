# PhotoGpsEditor
安卓照片 EXIF-GPS 编辑工具，绕过系统媒体库位置脱敏，读写图片 GPS 元数据，支持经纬度反向解析获取中文地名，兼容 JPG、HEIC。

## 为什么做这个
从 Android 10 开始，应用通过 `content://` 读取相册照片时，MediaProvider 默认返回已经去除定位信息的脱敏副本。很多时候照片本身保存了位置，普通 App 却读不到经纬度，就是这个原因。

想要读取原图里的位置元数据，需要两点：
- 在 `AndroidManifest.xml` 声明 `ACCESS_MEDIA_LOCATION`，并且运行时拿到用户授权
- 使用 `MediaStore.setRequireOriginal(uri)` 打开对应的 Uri

本项目按这套方案实现。同时支持从文件管理器直接按真实路径读取照片，避开 MediaStore 的脱敏机制。

## 功能
- 读取图片 EXIF：拍摄时间、相机厂商、机型、镜头、光圈、快门、ISO、焦距、闪光灯、白平衡、方向、原始 GPS 信息
- 读取 GPS 经纬度，自动反向解析为中文地名（OpenStreetMap / Photon）
- 地图选点设置位置（高德底图，支持普通地图 / 卫星图切换）
- 地名搜索定位
- 单张、多选、整个文件夹批量写入 GPS
- 写入位置时保留原始拍摄时间，不会自动更新为当前时间
- 写入前后自动备份副本，校验失败自动回滚原图

## 权限说明
| 权限 | 用途 |
| ---- | ---- |
| READ_MEDIA_IMAGES | 读取照片（Android 13+） |
| READ_EXTERNAL_STORAGE | 读取照片（Android 12 及以下） |
| ACCESS_MEDIA_LOCATION | 读取照片内嵌位置元数据，缺少该权限只能拿到脱敏图片 |
| INTERNET / ACCESS_NETWORK_STATE | 加载地图瓦片、地名搜索、反向地理编码 |

无广告 SDK、无数据统计上报、不请求通讯录等无关权限。

## 编译
Android Studio 打开项目根目录，Gradle 同步后直接构建。
- compileSdk：34
- minSdk：24
- targetSdk：34
- 语言：Java 17
- 核心依赖：`androidx.exifinterface:exifinterface:1.3.7`

## 已知限制
- 地名反查需要网络，离线状态仅展示经纬度
- 如果相机拍照本身没有保存 GPS，照片位置信息为空
- 地图瓦片来自高德，仅限个人自用
- HEIC 的写入效果取决于 `exifinterface` 支持情况，写入失败会自动回滚原图

## 协议
Apache-2.0。仅供个人学习自用，请勿用于篡改他人照片元数据。
