package com.example.build;

import com.example.parser.ErrorRecord;
import com.example.parser.ErrorParser;

/**
 * Listener interface for receiving parsed compiler error records.
 */
public interface OnErrorCapturedListener {
    /**
     * Called when an {@link ErrorRecord} has been captured and parsed from the process error stream.
     *
     * @param record the parsed error information
     */
    void onErrorCaptured(ErrorRecord record);
}
