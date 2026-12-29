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
// Words of a protocol file (.wsgd), where a line end closes a setting.
// No text is ever refused here: an unknown character gives the token UNEXPECTED,
// so that errors are found in the order of the file.
lexer grammar WsgdFileLexer;

STATISTICS : 'STATISTICS' -> pushMode(STATISTICS_HEAD) ;

PROTO_TYPE_DEFINITIONS : 'PROTO_TYPE_DEFINITIONS' -> pushMode(TYPES) ;

SETTING
    : ( 'PROTONAME'
      | 'PROTOSHORTNAME'
      | 'PROTOABBREV'
      | 'PARENT_SUBFIELD'
      | 'PARENT_SUBFIELD_VALUES'
      | 'PARENT_SUBFIELD_RANGE'
      | 'PARENT_HEURISTIC'
      | 'HEURISTIC_FUNCTION'
      | 'ADD_FOR_DECODE_AS_TABLE'
      | 'MSG_HEADER_TYPE'
      | 'MSG_ID_FIELD_NAME'
      | 'MSG_TITLE'
      | 'MSG_SUMMARY_SUBSIDIARY_FIELD_NAMES'
      | 'MSG_TOTAL_LENGTH'
      | 'MSG_HEADER_LENGTH'
      | 'MSG_TRAILER_LENGTH'
      | 'PACKET_CONTAINS_ONLY_COMPLETE_MSG'
      | 'PACKET_CONTAINS_ONLY_1_MSG'
      | 'MANAGE_WIRESHARK_PINFO'
      | 'MSG_MAIN_TYPE'
      | 'MSG_FROM_MAIN_TYPE'
      | 'MSG_TO_MAIN_TYPE'
      | 'SUBFIELD'
      | 'GLOBAL_DATA_TYPE'
      ) -> pushMode(VALUE)
    ;

LINE_END : '\r'? '\n' ;
COMMENT : '#' ~[\r\n]* -> skip ;
BLANK : [ \t\f\uFEFF]+ -> skip ;

// A whole word, so that the error shows it, and so that PROTONAMES is not PROTONAME.
UNKNOWN_WORD : [a-zA-Z0-9_]+ ;
UNEXPECTED : . ;

// The rest of the line, up to a comment. A '#' inside a quoted text is not a comment.
mode VALUE;

VALUE_TEXT : VALUE_START VALUE_PART* ;
VALUE_END : '\r'? '\n' -> type(LINE_END), popMode ;
VALUE_COMMENT : '#' ~[\r\n]* -> skip ;
VALUE_BLANK : [ \t\f\r]+ -> skip ;

fragment VALUE_START : QUOTED | ~[ \t\f\r\n#] ;
fragment VALUE_PART : QUOTED | ~[\r\n#] ;
// A backslash is a plain character: the first quote always ends the text (AMB-24).
fragment QUOTED : '"' ~["\r\n]* '"' ;

mode STATISTICS_HEAD;

HEAD_TEXT : QUOTED -> type(QUOTED_TEXT) ;
HEAD_OPEN : '[' -> type(OPEN), mode(STATISTICS_BODY) ;
HEAD_COMMENT : '#' ~[\r\n]* -> skip ;
HEAD_BLANK : [ \t\f\r\n]+ -> skip ;
HEAD_UNEXPECTED : . -> type(UNEXPECTED) ;

// A list may span several lines. Each '[' opens a mode, and each ']' closes one.
mode STATISTICS_BODY;

QUOTED_TEXT : QUOTED ;
OPEN : '[' -> pushMode(STATISTICS_BODY) ;
CLOSE : ']' -> popMode ;
COMMA : ',' ;
FIELD_NAME : [a-zA-Z_] [a-zA-Z0-9_.]* ;
BODY_COMMENT : '#' ~[\r\n]* -> skip ;
BODY_BLANK : [ \t\f\r\n]+ -> skip ;
BODY_UNEXPECTED : . -> type(UNEXPECTED) ;

// Everything up to the end of the file belongs to the other grammar.
mode TYPES;

TYPES_TEXT : [\u0000-\u{10FFFF}]+ ;
