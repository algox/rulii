/*
 * This software is licensed under the Apache 2 license, quoted below.
 *
 * Copyright (c) 1999-2026, Algorithmx Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.rulii.trace.record;

/**
 * What a {@link TraceWatch} has done since it started. Each top-level run it saw is counted once in {@code seen}
 * and in exactly one of {@code sampledOut}, {@code rejected}, {@code overLimit} or {@code recorded}; each recorded
 * run, once it ended, in exactly one of {@code kept} or {@code dropped}.
 *
 * @param seen top-level runs the watch saw.
 * @param sampledOut runs passed over by the sampling.
 * @param rejected runs the start condition did not choose (one that failed included).
 * @param overLimit runs not recorded because the most traces in flight were already being recorded.
 * @param recorded runs recorded.
 * @param kept traces given to the listeners.
 * @param dropped traces the keep condition did not keep (one that failed included).
 * @param conditionFailures checks of either condition that threw.
 * @author Max Arulananthan
 * @since 2.4
 */
public record WatchStats(long seen, long sampledOut, long rejected, long overLimit, long recorded, long kept,
                         long dropped, long conditionFailures) {
}
