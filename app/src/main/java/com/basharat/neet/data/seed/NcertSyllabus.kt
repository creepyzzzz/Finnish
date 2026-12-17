package com.basharat.neet.data.seed

import com.basharat.neet.data.Subject
import com.basharat.neet.data.Subject.BOTANY
import com.basharat.neet.data.Subject.CHEMISTRY
import com.basharat.neet.data.Subject.PHYSICS
import com.basharat.neet.data.Subject.ZOOLOGY
import com.basharat.neet.data.db.ChapterEntity

/**
 * NCERT rationalised syllabus (Reprint 2026-27), 79 chapters.
 * Physics 28 (14 + 14), Chemistry 19 (9 + 10), Botany 17 (10 + 7), Zoology 15 (9 + 6).
 * The Botany/Zoology split is the common coaching convention, not an official NTA list.
 *
 * Ids are stable forever: "phy11_04", "che12_10", "bio11_09". Biology ids keep the NCERT book number,
 * so a chapter can move between Botany and Zoology without a new id.
 * Never change or reuse an id; add a Room migration if the syllabus changes.
 */
object NcertSyllabus {

    private val physics11 = listOf(
        "Units and Measurements", "Motion in a Straight Line", "Motion in a Plane", "Laws of Motion",
        "Work, Energy and Power", "System of Particles and Rotational Motion", "Gravitation",
        "Mechanical Properties of Solids", "Mechanical Properties of Fluids", "Thermal Properties of Matter",
        "Thermodynamics", "Kinetic Theory", "Oscillations", "Waves",
    )
    private val physics12 = listOf(
        "Electric Charges and Fields", "Electrostatic Potential and Capacitance", "Current Electricity",
        "Moving Charges and Magnetism", "Magnetism and Matter", "Electromagnetic Induction", "Alternating Current",
        "Electromagnetic Waves", "Ray Optics and Optical Instruments", "Wave Optics",
        "Dual Nature of Radiation and Matter", "Atoms", "Nuclei",
        "Semiconductor Electronics: Materials, Devices and Simple Circuits",
    )
    private val chemistry11 = listOf(
        "Some Basic Concepts of Chemistry", "Structure of Atom", "Classification of Elements and Periodicity in Properties",
        "Chemical Bonding and Molecular Structure", "Thermodynamics", "Equilibrium", "Redox Reactions",
        "Organic Chemistry: Some Basic Principles and Techniques", "Hydrocarbons",
    )
    private val chemistry12 = listOf(
        "Solutions", "Electrochemistry", "Chemical Kinetics", "The d- and f-Block Elements", "Coordination Compounds",
        "Haloalkanes and Haloarenes", "Alcohols, Phenols and Ethers", "Aldehydes, Ketones and Carboxylic Acids",
        "Amines", "Biomolecules",
    )
    private val biology11 = listOf(
        "The Living World" to BOTANY,
        "Biological Classification" to BOTANY,
        "Plant Kingdom" to BOTANY,
        "Animal Kingdom" to ZOOLOGY,
        "Morphology of Flowering Plants" to BOTANY,
        "Anatomy of Flowering Plants" to BOTANY,
        "Structural Organisation in Animals" to ZOOLOGY,
        "Cell: The Unit of Life" to BOTANY,
        "Biomolecules" to ZOOLOGY,
        "Cell Cycle and Cell Division" to BOTANY,
        "Photosynthesis in Higher Plants" to BOTANY,
        "Respiration in Plants" to BOTANY,
        "Plant Growth and Development" to BOTANY,
        "Breathing and Exchange of Gases" to ZOOLOGY,
        "Body Fluids and Circulation" to ZOOLOGY,
        "Excretory Products and their Elimination" to ZOOLOGY,
        "Locomotion and Movement" to ZOOLOGY,
        "Neural Control and Coordination" to ZOOLOGY,
        "Chemical Coordination and Integration" to ZOOLOGY,
    )
    private val biology12 = listOf(
        "Sexual Reproduction in Flowering Plants" to BOTANY,
        "Human Reproduction" to ZOOLOGY,
        "Reproductive Health" to ZOOLOGY,
        "Principles of Inheritance and Variation" to BOTANY,
        "Molecular Basis of Inheritance" to BOTANY,
        "Evolution" to ZOOLOGY,
        "Human Health and Disease" to ZOOLOGY,
        "Microbes in Human Welfare" to BOTANY,
        "Biotechnology: Principles and Processes" to ZOOLOGY,
        "Biotechnology and its Applications" to ZOOLOGY,
        "Organisms and Populations" to BOTANY,
        "Ecosystem" to BOTANY,
        "Biodiversity and Conservation" to BOTANY,
    )

    private fun book(prefix: String, subject: Subject, classLevel: Int, titles: List<String>) =
        titles.mapIndexed { i, t -> chapter(prefix, subject, classLevel, i + 1, t) }

    private fun bio(classLevel: Int, titles: List<Pair<String, Subject>>) =
        titles.mapIndexed { i, (t, s) -> chapter("bio", s, classLevel, i + 1, t) }

    private fun chapter(prefix: String, subject: Subject, classLevel: Int, n: Int, title: String) = ChapterEntity(
        id = "%s%d_%02d".format(prefix, classLevel, n),
        subject = subject,
        classLevel = classLevel,
        ncertNumber = n,
        title = title,
        sortOrder = (classLevel - 11) * 100 + n,
    )

    val chapters: List<ChapterEntity> =
        book("phy", PHYSICS, 11, physics11) + book("phy", PHYSICS, 12, physics12) +
            book("che", CHEMISTRY, 11, chemistry11) + book("che", CHEMISTRY, 12, chemistry12) +
            bio(11, biology11) + bio(12, biology12)

    /** v0.21.0: the NCERT name of a chapter id (for "leave empty for the NCERT name" after a rename). */
    val titleById: Map<String, String> by lazy { chapters.associate { it.id to it.title } }
}
