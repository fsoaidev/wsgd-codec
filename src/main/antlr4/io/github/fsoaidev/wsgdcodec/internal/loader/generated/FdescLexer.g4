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
// Words of a format file (.fdesc), and of the expressions of a protocol file.
// No text is ever refused here: an unknown character gives the token UNEXPECTED,
// so that errors are found in the order of the file.
lexer grammar FdescLexer;

// Words with a fixed meaning. A field can have the name of most of them (AMB-25).
ALIAS : 'alias' ;
BREAK : 'break' ;
CALL : 'call' ;
CASE : 'case' ;
CONST : 'const' ;
CONTINUE : 'continue' ;
DEFAULT : 'default' ;
DO : 'do' ;
ELSE : 'else' ;
FUNCTION : 'function' ;
HIDE : 'hide' ;
IF : 'if' ;
INCLUDE : 'include' -> pushMode(FILE_NAME_MODE) ;
LOOP_SIZE_BITS : 'loop_size_bits' ;
LOOP_SIZE_BYTES : 'loop_size_bytes' ;
RETURN : 'return' ;
SET : 'set' ;
STRUCT : 'struct' ;
SWITCH : 'switch' ;
SWITCH_EXPR : 'switch_expr' ;
VAR : 'var' ;
WHILE : 'while' ;
ENUM_SIZE : 'enum' [0-9]+ ;
BITFIELD_SIZE : 'bitfield' [0-9]+ ;

// Words with a meaning at some places only. Elsewhere they can name a field.
AS : 'as' ;
AS_HOST : 'as_host' ;
BIG_ENDIAN : 'big_endian' ;
BYTE_ORDER : 'byte_order' ;
CHAT : 'chat' ;
CHECK_EOF_DISTANCE_BITS : 'check_eof_distance_bits' ;
CHECK_EOF_DISTANCE_BYTES : 'check_eof_distance_bytes' ;
DEBUG : 'DEBUG' ;
DEBUG_PRINT : 'debug_print' ;
DECODER : 'decoder' ;
ERROR : 'error' ;
EXPAND : 'expand' ;
FATAL : 'fatal' ;
GOTO_POSITION : 'goto_position' ;
IN : 'in' ;
IN_OUT : 'in_out' ;
LITTLE_ENDIAN : 'little_endian' ;
MOVE_POSITION_BITS : 'move_position_bits' ;
MOVE_POSITION_BYTES : 'move_position_bytes' ;
NOTE : 'note' ;
OUT : 'out' ;
OUTPUT : 'output' ;
PRINT : 'print' ;
SAVE_POSITION : 'save_position' ;
WARNING : 'warning' ;

IDENTIFIER : [a-zA-Z_] [a-zA-Z0-9_]* ;

INTEGER : [0-9]+ | '0' [xX] [0-9a-fA-F]+ ;
FLOAT
    : [0-9]+ '.' [0-9]* EXPONENT?
    | '.' [0-9]+ EXPONENT?
    | [0-9]+ EXPONENT
    ;
fragment EXPONENT : [eE] [+-]? [0-9]+ ;

// After the numbers: a text of the same length that is a number, such as 0x1f or 1e5, stays one (AMB-63).
DIGITS_FIRST : [0-9]+ [a-zA-Z_] [a-zA-Z0-9_]* ;

EMPTY_TEXT : '""' ;
// A backslash is a plain character: the first quote always ends the text (AMB-24). Apostrophes do the same. The ends
// of lines belong to the text, and the blanks that follow them too.
TEXT : '"' ~["]+ '"' | '\'' ~[']* '\'' ;

// Attributes whose value is free text. After ':', the same words can also be a comparison.
OPEN_FREE_TEXT : '{' SPACE* FREE_TEXT_NAME SPACE* '=' -> pushMode(FREE_TEXT_MODE) ;
NEXT_FREE_TEXT : ':' SPACE* FREE_TEXT_NAME SPACE* '=' { _input.LA(1) != '=' }? -> pushMode(FREE_TEXT_MODE) ;
fragment FREE_TEXT_NAME : 'd' | 'dissector' ;

OPEN_BRACE : '{' ;
CLOSE_BRACE : '}' ;
OPEN_BRACKET : '[' ;
CLOSE_BRACKET : ']' ;
OPEN_PARENTHESIS : '(' ;
CLOSE_PARENTHESIS : ')' ;
SEMICOLON : ';' ;
COMMA : ',' ;
DOT : '.' ;
SCOPE : '::' ;
COLON : ':' ;
QUESTION : '?' ;

POWER : '**' ;
STAR : '*' ;
SLASH : '/' ;
PERCENT : '%' ;
PLUS : '+' ;
MINUS : '-' ;
SHIFT_LEFT : '<<' ;
SHIFT_RIGHT : '>>' ;
LESS_OR_EQUAL : '<=' ;
GREATER_OR_EQUAL : '>=' ;
LESS : '<' ;
GREATER : '>' ;
EQUAL : '==' ;
NOT_EQUAL : '!=' ;
AND_THEN : '&&' ;
OR_ELSE : '||' ;
BIT_AND : '&' ;
BIT_OR : '|' ;
BIT_XOR : '^' ;
BIT_NOT : '~' ;
NOT : '!' ;
ASSIGN : '=' ;

COMMENT : '#' ~[\r\n]* -> skip ;
BLANK : ( SPACE | [\r\n] )+ -> skip ;
UNEXPECTED : . ;

fragment SPACE : [ \t\f\uFEFF] ;

// Name of an included file, with or without quotes.
mode FILE_NAME_MODE;

QUOTED_FILE_NAME : '"' ~["\r\n]+ '"' ;
FILE_NAME : FILE_CHARACTER ( ( FILE_CHARACTER | [ \t] )* FILE_CHARACTER )? ;
FILE_END : ';' -> type(SEMICOLON), popMode ;
FILE_COMMENT : '#' ~[\r\n]* -> skip ;
FILE_BLANK : [ \t\f\r\n]+ -> skip ;
FILE_UNEXPECTED : . -> type(UNEXPECTED) ;

fragment FILE_CHARACTER : ~[ \t\f\r\n;#"] ;

// Free text goes on up to '}': what looks like another attribute belongs to it (AMB-23).
mode FREE_TEXT_MODE;

FREE_TEXT : ~[}\r\n]+ ;
FREE_TEXT_END : '}' -> type(CLOSE_BRACE), popMode ;
FREE_TEXT_UNEXPECTED : [\r\n] -> type(UNEXPECTED), popMode ;
