package com.github.gcolin.school;

public class School {

    private Integer id;
    private String uai;
    private String name;
    private String commune;
    private String codeDepartement;
    private String typeEtablissement;

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getUai() {
        return uai;
    }

    public void setUai(String uai) {
        this.uai = uai;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCommune() {
        return commune;
    }

    public void setCommune(String commune) {
        this.commune = commune;
    }

    public String getCodeDepartement() {
        return codeDepartement;
    }

    public void setCodeDepartement(String codeDepartement) {
        this.codeDepartement = codeDepartement;
    }

    public String getTypeEtablissement() {
        return typeEtablissement;
    }

    public void setTypeEtablissement(String typeEtablissement) {
        this.typeEtablissement = typeEtablissement;
    }

    public String displayLabel() {
        StringBuilder sb = new StringBuilder();
        if (name != null) {
            sb.append(name);
        }
        if (commune != null && !commune.isBlank()) {
            if (!sb.isEmpty()) {
                sb.append(" — ");
            }
            sb.append(commune);
        }
        if (uai != null && !uai.isBlank()) {
            if (!sb.isEmpty()) {
                sb.append(" (");
            }
            sb.append(uai);
            if (name != null || (commune != null && !commune.isBlank())) {
                sb.append(')');
            }
        }
        return sb.toString();
    }
}
