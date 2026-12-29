/*
 * Copyright (C) 2023 Divyansh Shekhar Gaur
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
package org.goodload.goodload.reporting.data;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * Report of an action iteration.
 *
 * @author Divyansh Shekhar Gaur <divyanshshekhar@users.noreply.github.com>
 * @since 1.0
 */
@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
public class ActionReport extends Report {

    /**
     * Denotes the iteration for which this report was generated.
     */
    private int iterationIndex;

    private String errorMessage;

    /**
     * Retain the first failure so each action iteration counts only once.
     */
    public void fail(String message) {
        if (isEndedNormally()) {
            errorMessage = message == null || message.isBlank() ? "Execution failed" : message;
            setEndedNormally(false);
        }
    }

    public ActionReport(String actionId) {
        super(actionId);
    }
}
