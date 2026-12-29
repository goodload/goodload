/*
 * Copyright (C) 2021 Divyansh Shekhar Gaur
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.goodload.goodload.core.exceptions;

/**
 * Thrown when execution of an executable failed due to some error.
 *
 * @author Divyansh Shekhar Gaur <divyanshshekhar@users.noreply.github.com>
 *
 * @since 1.0
 */
public class ExecutionFailedException extends RuntimeException {
    /**
     * Stable failure category for the report. DSLs may override this to
     * provide a safe description without request data or exception details.
     */
    public String getReportMessage() {
        return (getCause() == null ? this : getCause()).getClass().getSimpleName();
    }

    /**
     * @since 1.0
     */
    public ExecutionFailedException() {
    }

    /**
     * @since 1.0
     */
    public ExecutionFailedException(String message, Throwable cause) {
        super(message, cause);
    }

    public ExecutionFailedException(Throwable cause) {
        super(cause);
    }
}
