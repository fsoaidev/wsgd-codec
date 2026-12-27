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
// Format file (.fdesc), and expressions of a protocol file.
//
// Every nesting goes through '(', '[', '{' or '?': no rule calls itself without one
// of them. The nesting depth can then be checked on the words, before parsing.
parser grammar FdescParser;

options { tokenVocab = FdescLexer; }

// Entry points

formatFile : definition* EOF ;

singleExpression : expression EOF ;

mainType : IDENTIFIER ( OPEN_PARENTHESIS expression CLOSE_PARENTHESIS )? EOF ;

// Definitions

definition
    : INCLUDE ( FILE_NAME | QUOTED_FILE_NAME ) SEMICOLON                                # includeDefinition
    | ENUM_SIZE IDENTIFIER SEMICOLON                                                    # enumDeclaration
    | ENUM_SIZE IDENTIFIER AS IDENTIFIER SEMICOLON                                      # enumCopy
    | ENUM_SIZE IDENTIFIER ( EXPAND IDENTIFIER )? OPEN_BRACE enumEntry* CLOSE_BRACE SEMICOLON?
                                                                                        # enumDefinition
    | BITFIELD_SIZE IDENTIFIER SEMICOLON                                                # bitfieldDeclaration
    | BITFIELD_SIZE IDENTIFIER block SEMICOLON?                                         # bitfieldDefinition
    | STRUCT IDENTIFIER SEMICOLON                                                       # structDeclaration
    | STRUCT IDENTIFIER printClause? block SEMICOLON?                                   # structDefinition
    | SWITCH IDENTIFIER SEMICOLON                                                       # switchDeclaration
    | SWITCH IDENTIFIER IDENTIFIER? valueCases SEMICOLON?                               # switchDefinition
    | SWITCH_EXPR IDENTIFIER conditionCases SEMICOLON?                                  # switchExprDefinition
    | ALIAS IDENTIFIER typeUse SEMICOLON                                                # aliasDefinition
    | CONST IDENTIFIER scopedName ASSIGN expression SEMICOLON                           # constDefinition
    | FUNCTION IDENTIFIER IDENTIFIER
        OPEN_PARENTHESIS ( parameter ( COMMA parameter )* )? CLOSE_PARENTHESIS block SEMICOLON?
                                                                                        # functionDefinition
    | byteOrder                                                                         # byteOrderDefinition
    | textCommand                                                                       # textCommandDefinition
    | outputCommand                                                                     # outputDefinition
    | DEBUG                                                                             # debugFlag
    ;

enumEntry : anyWord ( MINUS? INTEGER | MINUS ) ;

parameter : ( IN | OUT | IN_OUT ) typeUse word ( ASSIGN expression )? ;

printClause : PRINT OPEN_PARENTHESIS expression ( COMMA expression )* CLOSE_PARENTHESIS ;

valueCases : OPEN_BRACE valueCase* CLOSE_BRACE ;

valueCase : ( CASE caseValue | DEFAULT ) caseEnd statement* ;

caseValue : MINUS? INTEGER | text | scopedName ;

conditionCases : OPEN_BRACE conditionCase* CLOSE_BRACE ;

conditionCase
    : ( CASE OPEN_PARENTHESIS expression CLOSE_PARENTHESIS | DEFAULT ) caseEnd statement*
    ;

caseEnd : COLON ;

// Content of a type

block : OPEN_BRACE statement* CLOSE_BRACE ;

statement
    : HIDE? typeUse fieldName SEMICOLON                                                 # fieldStatement
    | HIDE? STRUCT printClause? block dimension* fieldName SEMICOLON                    # inlineStruct
    | HIDE? BITFIELD_SIZE block dimension* fieldName SEMICOLON                          # inlineBitfield
    | HIDE? VAR typeUse word ASSIGN expression SEMICOLON                                # varStatement
    | SWITCH OPEN_PARENTHESIS expression CLOSE_PARENTHESIS valueCases SEMICOLON?        # inlineSwitch
    | SWITCH_EXPR conditionCases SEMICOLON?                                             # inlineSwitchExpr
    | SET reference ASSIGN expression SEMICOLON                                         # setStatement
    | IF condition block ( ELSE IF condition block )* ( ELSE block )? SEMICOLON?        # ifStatement
    | WHILE condition block SEMICOLON?                                                  # whileStatement
    | DO block WHILE condition SEMICOLON                                                # doStatement
    | ( LOOP_SIZE_BYTES | LOOP_SIZE_BITS ) expression block SEMICOLON?                  # loopStatement
    | CONTINUE SEMICOLON                                                                # continueStatement
    | BREAK SEMICOLON                                                                   # breakStatement
    | RETURN expression? SEMICOLON                                                      # returnStatement
    | CALL reference arguments SEMICOLON                                                # callStatement
    | DECODER word SEMICOLON                                                            # decoderStatement
    | ( SAVE_POSITION | GOTO_POSITION ) word SEMICOLON                                  # namedPosition
    | ( MOVE_POSITION_BYTES | MOVE_POSITION_BITS ) expression SEMICOLON                 # movePosition
    | ( CHECK_EOF_DISTANCE_BYTES | CHECK_EOF_DISTANCE_BITS ) expression SEMICOLON       # checkEofDistance
    | byteOrder                                                                         # byteOrderStatement
    | textCommand                                                                       # textStatement
    | outputCommand                                                                     # outputStatement
    ;

condition : OPEN_PARENTHESIS expression CLOSE_PARENTHESIS ;

byteOrder : BYTE_ORDER ( BIG_ENDIAN | LITTLE_ENDIAN | AS_HOST ) SEMICOLON ;

outputCommand : OUTPUT ( PLUS PLUS | MINUS MINUS ) SEMICOLON ;

textCommand
    : ( PRINT | DEBUG_PRINT | CHAT | NOTE | WARNING | ERROR | FATAL ) textArgument SEMICOLON
    ;

textArgument
    : text
    | OPEN_PARENTHESIS expression ( COMMA expression )* CLOSE_PARENTHESIS
    | OPEN_PARENTHESIS ( ALIAS | STRUCT | SWITCH ) CLOSE_PARENTHESIS
    | reference ( DOT STAR )?
    ;

// Types

// Specifications may come before the size, as in: string{decoder=unpack}(5)
typeUse
    : IDENTIFIER attributes* ( ( typeArgument | dimension ) ( attributes | dimension )* )?
    ;

typeArgument : OPEN_PARENTHESIS ( STAR | expression ) CLOSE_PARENTHESIS ;

dimension : OPEN_BRACKET ( STAR | PLUS | expression ) CLOSE_BRACKET ;

attributes
    : ( OPEN_BRACE attribute | OPEN_FREE_TEXT freeText ) nextAttribute* CLOSE_BRACE
    ;

nextAttribute
    : COLON attribute
    | NEXT_FREE_TEXT freeText
    | NEXT_ATTRIBUTE expression
    ;

// A name alone is the short form of a display.
attribute : word ( ASSIGN expression )? ;

freeText : FREE_TEXT* ;

fieldName : word | EMPTY_TEXT ;

// Expressions. Priorities are those of the C language (AMB-11).

expression : operation ( QUESTION expression COLON operation )* ;

operation
    : power                                                                             # simpleOperation
    | operation ( STAR | SLASH | PERCENT ) operation                                    # binaryOperation
    | operation ( PLUS | MINUS ) operation                                              # binaryOperation
    | operation ( SHIFT_LEFT | SHIFT_RIGHT ) operation                                  # binaryOperation
    | operation ( LESS | LESS_OR_EQUAL | GREATER | GREATER_OR_EQUAL ) operation         # binaryOperation
    | operation ( EQUAL | NOT_EQUAL ) operation                                         # binaryOperation
    | operation BIT_AND operation                                                       # binaryOperation
    | operation BIT_XOR operation                                                       # binaryOperation
    | operation BIT_OR operation                                                        # binaryOperation
    | operation AND_THEN operation                                                      # binaryOperation
    | operation OR_ELSE operation                                                       # binaryOperation
    ;

power : signedValue ( POWER signedValue )* ;

signedValue : ( PLUS | MINUS | NOT | BIT_NOT )* value ;

value
    : INTEGER                                                                           # integerValue
    | FLOAT                                                                             # floatValue
    | text                                                                              # textValue
    | OPEN_PARENTHESIS expression CLOSE_PARENTHESIS                                     # nestedValue
    | scopedName                                                                        # constantValue
    | reference arguments?                                                              # referenceValue
    ;

arguments : OPEN_PARENTHESIS ( expression ( COMMA expression )* )? CLOSE_PARENTHESIS ;

reference : word ( DOT word | OPEN_BRACKET expression CLOSE_BRACKET )* ;

scopedName : word ( SCOPE anyWord )+ ;

text : EMPTY_TEXT | TEXT ;

// Names

word
    : IDENTIFIER | AS | AS_HOST | BIG_ENDIAN | BYTE_ORDER | CHAT | CHECK_EOF_DISTANCE_BITS
    | CHECK_EOF_DISTANCE_BYTES | DEBUG | DEBUG_PRINT | DECODER | ERROR | EXPAND | FATAL | GOTO_POSITION
    | IN | IN_OUT | LITTLE_ENDIAN | MOVE_POSITION_BITS | MOVE_POSITION_BYTES | NOTE | OUT | OUTPUT | PRINT
    | SAVE_POSITION | WARNING
    ;

anyWord
    : word | ALIAS | BREAK | CALL | CASE | CONST | CONTINUE | DEFAULT | DO | ELSE | FUNCTION | HIDE | IF
    | LOOP_SIZE_BITS | LOOP_SIZE_BYTES | RETURN | SET | STRUCT | SWITCH | SWITCH_EXPR | VAR | WHILE
    | ENUM_SIZE | BITFIELD_SIZE
    ;
