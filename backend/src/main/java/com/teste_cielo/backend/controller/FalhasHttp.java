package com.teste_cielo.backend.controller;

import java.io.IOException;

import com.teste_cielo.backend.dominio.FalhaAplicacao.Tipo;
import com.teste_cielo.backend.dominio.FalhaAplicacao;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class FalhasHttp {
    @ExceptionHandler(FalhaAplicacao.class)
    void traduzir(FalhaAplicacao falha, HttpServletResponse resposta) throws IOException {
        resposta.sendError(status(falha.tipo()).value(), falha.getMessage());
    }

    static HttpStatus status(Tipo tipo) {
        return switch (tipo) {
            case REQUISICAO_INVALIDA -> HttpStatus.BAD_REQUEST;
            case NAO_AUTORIZADO -> HttpStatus.UNAUTHORIZED;
            case ACESSO_NEGADO -> HttpStatus.FORBIDDEN;
            case NAO_ENCONTRADO -> HttpStatus.NOT_FOUND;
            case CONFLITO -> HttpStatus.CONFLICT;
            case PARCELA_INELEGIVEL -> HttpStatus.UNPROCESSABLE_CONTENT;
            case RESPOSTA_INVALIDA_DA_CENTRAL -> HttpStatus.BAD_GATEWAY;
            case CENTRAL_INDISPONIVEL -> HttpStatus.SERVICE_UNAVAILABLE;
            case TEMPO_ESGOTADO -> HttpStatus.GATEWAY_TIMEOUT;
        };
    }
}
