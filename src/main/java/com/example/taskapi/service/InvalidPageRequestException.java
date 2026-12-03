package com.example.taskapi.service;

public class InvalidPageRequestException extends RuntimeException {

  public InvalidPageRequestException(String message) {
    super(message);
  }
}
