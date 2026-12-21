package com.prabincode.vajrafs.data.shizuku;

interface IShizukuFileService {
    void destroy();
    boolean exists(String path);
    boolean isDirectory(String path);
    // Each entry: name \u001F path \u001F isDir(1/0) \u001F size \u001F lastModified
    String[] listDirectory(String path);
    boolean mkdirs(String path);
    boolean createFile(String path);
    boolean deleteRecursively(String path);
    boolean renameTo(String sourcePath, String destPath);
    boolean copyFile(String sourcePath, String destPath);
}
