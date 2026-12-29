package com.businessos.lead;

import java.util.List;

/** Each checked-in employee's list size after generating, and what is still unassigned. */
public record GenerateResponse(List<Employee> employees, long unassigned) {

    public record Employee(String name, int total) {}
}
