package com.hieuwill.salonxecu

import androidx.core.content.FileProvider

/**
 * FileProvider riêng cho chức năng chia sẻ ảnh.
 * Tách thành lớp con để không trùng với FileProvider đã khai báo sẵn trong Manifest.
 */
class ShareFileProvider : FileProvider()
