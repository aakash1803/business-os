package com.businessos.files;

/** Keeps the bytes of uploaded documents. Who may see them is decided by the caller. */
public interface FileStorage {

    void put(String key, byte[] content, String contentType);

    byte[] get(String key);

    void delete(String key);
}
