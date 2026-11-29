package com.example.demo.controller;

import com.example.demo.config.Nifty50Properties;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/instruments")
public class InstrumentController {

    private final Nifty50Properties nifty50Properties;

    public InstrumentController(Nifty50Properties nifty50Properties) {
        this.nifty50Properties = nifty50Properties;
    }

    @GetMapping
    public List<Nifty50Properties.Stock> instruments() {
        return nifty50Properties.nifty50();
    }
}
