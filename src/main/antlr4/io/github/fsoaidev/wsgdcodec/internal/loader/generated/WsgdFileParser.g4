/*
 * Copyright 2026 fsoaidev
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
// Protocol file (.wsgd): one setting per line, then type definitions.
// Values and definitions are read by the grammar Fdesc.
parser grammar WsgdFileParser;

options { tokenVocab = WsgdFileLexer; }

protocolFile
    : LINE_END* ( setting ( LINE_END+ | EOF ) )* typeSection? EOF
    ;

setting
    : SETTING VALUE_TEXT                                        # valueSetting
    | STATISTICS QUOTED_TEXT OPEN statisticsEntries CLOSE       # statisticsSetting
    ;

statisticsEntries
    : statisticsTopic ( COMMA statisticsTopic )* COMMA?
    | statisticsMenu ( COMMA statisticsMenu )* COMMA?
    ;

statisticsTopic : QUOTED_TEXT FIELD_NAME ;

statisticsMenu : QUOTED_TEXT OPEN statisticsTopic ( COMMA statisticsTopic )* COMMA? CLOSE ;

typeSection : PROTO_TYPE_DEFINITIONS TYPES_TEXT? ;
