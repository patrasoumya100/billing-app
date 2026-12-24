package com.example.billing.model;

import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.List;

/** The raw material needed to make a number of pieces of one product. */
@Entity
@Table(name = "production_recipe")
public class Recipe {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String product;
    private int pieces;

    @ElementCollection
    @CollectionTable(name = "production_recipe_material")
    @OrderColumn
    private List<BatchMaterial> materials = new ArrayList<>();

    public Long getId() { return id; }
    public String getProduct() { return product; }
    public void setProduct(String product) { this.product = product; }
    public int getPieces() { return pieces; }
    public void setPieces(int pieces) { this.pieces = pieces; }
    public List<BatchMaterial> getMaterials() { return materials; }
}
