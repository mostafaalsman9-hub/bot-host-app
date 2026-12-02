package com.muostafa.bothost.engine;
public class StopException extends Error {
    public StopException() { super("stopped", null, false, false); }
}
